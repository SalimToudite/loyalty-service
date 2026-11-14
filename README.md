# loyalty-service — Programme de fidélité Carrefour

Microservice Spring Boot qui gère les **points de fidélité** des clients :

- **US 1** : le client gagne des points à chaque achat et les dépense en **paiement**, en **bon d'achat** ou en **don** à une association ;
- **US 2** : les points **expirent** après un an, les **plus anciens d'abord**, et le client est **prévenu 30 jours avant**.

Les achats arrivent par **Kafka** (depuis la caisse), les dépenses par une **API REST** (depuis l'application client),
et chaque changement est publié sur **Kafka** pour les autres services (CRM, notifications…).

| Document | Contenu |
|---|---|
| [docs/criteres-acceptation.md](docs/criteres-acceptation.md) | Hypothèses métier et critères d'acceptation (CA-01 à CA-18), chacun relié à son test |
| [docs/architecture.md](docs/architecture.md) | Diagrammes : modèle du domaine, architecture hexagonale, parcours d'un achat |

## Stack

Java 25 · Spring Boot 4.1 · Spring Kafka · Spring Data JPA · H2 (base en mémoire) · JUnit 5 / AssertJ · Docker Compose

## Lancer le projet

**Prérequis** : JDK 25 et Docker.

```bash
# 1. Kafka + Kafka UI
docker compose up -d

# 2. L'application (port 8080)
./mvnw spring-boot:run        # Windows : mvnw.cmd spring-boot:run
```

| Service | Adresse |
|---|---|
| API REST | http://localhost:8080 |
| Kafka | localhost:9092 |
| Kafka UI (topics, messages, consommateurs) | http://localhost:8081 |

## Tester

### Tests automatisés

```bash
./mvnw test
```

| Niveau | Classe | Ce qui est vérifié |
|---|---|---|
| Domaine (Java pur) | `LoyaltyAccountTest`, `PointLotTest`, `LoyaltyRulesTest` | Toutes les règles métier : gain, FIFO, paiement / bon / don, expiration, rappel |
| Application | `LoyaltyServiceTest` | Orchestration, avec un repository et un publisher en mémoire |
| Persistance | `JpaLoyaltyAccountRepositoryTest` | Sauvegarde et relecture dans H2 |
| REST | `LoyaltyControllerTest` | Codes HTTP et messages d'erreur |
| Tâche de nuit | `ExpirationJobTest` | Un client en erreur ne bloque pas les autres |
| Bout en bout | `LoyaltyKafkaIntegrationTest` | Kafka embarqué : achat → points → événement publié ; expiration et rappel publiés |

### Tests manuels

1. **Envoyer un achat** : dans Kafka UI, *Topics → `purchases.completed` → Produce Message*, clé `client-42` :
   ```json
   {"purchaseId":"achat-1","customerId":"client-42","amountPaid":742.99,"purchasedAt":"2026-11-14T10:00:00Z"}
   ```
2. **Dépenser** : importer [postman/loyalty-service.postman_collection.json](postman/loyalty-service.postman_collection.json)
   dans Postman, puis *Run collection* (cas nominaux et cas d'erreur, avec vérification des codes HTTP).
3. **Voir les événements publiés** : dans Kafka UI, topic `loyalty.events`, onglet *Messages*.
4. **Tester l'expiration sans attendre 2h du matin** : lancer l'application avec la variable d'environnement
   `LOYALTY_EXPIRATION_CRON=0 * * * * *` (la tâche tourne alors chaque minute), puis envoyer un achat daté de plus de
   335 jours (rappel) ou de plus de 365 jours (expiration).

## Interfaces

### API REST

| Méthode | URL | Corps | Réponse |
|---|---|---|---|
| `GET` | `/api/customers/{customerId}/balance` | — | `200` `{"customerId":"client-42","points":742}` |
| `POST` | `/api/customers/{customerId}/redemptions` | `{"type":"PAYMENT","points":250,"orderId":"commande-789"}` | `201` + détail de la dépense (2,50 €) |
| | | `{"type":"VOUCHER","points":500}` | `201` + code `CRF-XXXXXXXXXXXX`, valable 90 jours |
| | | `{"type":"DONATION","points":150,"charityId":"RESTOS_DU_COEUR"}` | `201` |

Les erreurs suivent le format standard `ProblemDetail` :

| Code | Cas |
|---|---|
| `400` | Demande invalide (type manquant, bon pas multiple de 100, association inconnue…) |
| `404` | Client sans compte fidélité |
| `409` | Le compte a été modifié en même temps par une autre opération (réessayer) |
| `422` | Solde insuffisant |

### Kafka

| Topic | Sens | Clé | Contenu |
|---|---|---|---|
| `purchases.completed` | entrée | n° client | Achat terminé en caisse : `purchaseId`, `customerId`, `amountPaid`, `purchasedAt` |
| `loyalty.events` | sortie | n° client | Événement JSON ; son type est dans l'en-tête `eventType` : `PointsEarned`, `PointsRedeemed`, `PointsExpired`, `PointsExpiringSoon` |

Le service de notification (hors périmètre) consomme `loyalty.events` et envoie un email / push pour chaque `PointsExpiringSoon`.

## Architecture

Architecture **hexagonale** (ports & adapters) : les règles métier sont au centre, sans aucune dépendance technique.

```
com.carrefour.loyalty
├── domain          Règles métier en Java pur : LoyaltyAccount, PointLot, LoyaltyRules, événements
├── application     LoyaltyService (cas d'utilisation) + ports LoyaltyAccountRepository, LoyaltyEventPublisher
├── adapter
│   ├── in          Qui appelle le service : REST, listener Kafka, tâche planifiée de 2h
│   └── out         Ce que le service appelle : JPA/H2, publication Kafka
└── config          Assemblage Spring (règles lues dans application.yml, horloge, service)
```

Les dépendances vont toujours **vers le centre** : le domaine ne connaît ni Spring, ni Kafka, ni JPA.
On peut donc tester toutes les règles en quelques millisecondes, et changer de base ou de broker sans toucher au métier.

## Choix techniques

| Sujet | Choix | Pourquoi |
|---|---|---|
| Expiration FIFO | Chaque achat crée un **lot** de points avec sa propre date d'expiration ; on dépense d'abord le lot qui expire le plus tôt | Un simple total ne permet pas de savoir quels points expirent quand |
| Expiration en temps réel | Un lot est inutilisable **dès** sa date d'expiration ; la tâche de 2h ne fait que le mettre à zéro et publier l'événement | Le solde est toujours juste, même si la tâche n'est pas encore passée |
| Doublons Kafka | Kafka livre « au moins une fois » : un achat déjà crédité est ignoré (`purchaseId`), avec une contrainte d'unicité en base en sécurité | Ne jamais créditer deux fois le même achat |
| Publication des événements | Envoyés sur Kafka **après le commit** de la transaction | Ne jamais annoncer un changement qui n'a pas été enregistré |
| Concurrence | Verrouillage optimiste (`@Version`) sur le compte | Deux dépenses simultanées ne peuvent pas utiliser les mêmes points |
| Tâche de nuit | Une transaction **par client** ; traitement idempotent (peut tourner deux fois sans effet) | Un compte en erreur ne bloque pas les autres ; relance sans risque |
| Argent | `BigDecimal` | Pas d'erreur d'arrondi comme avec `double` |
| Temps | `Instant` (UTC) et `Clock` injectée | Pas de problème de fuseau horaire ; tests reproductibles avec une horloge fixe |
| Règles métier | Dans `application.yml` | Changer une règle (ex. 2 points par euro) sans recompiler |

Les hypothèses métier (1 point par euro, 100 points = 1 €, bon de 500 points minimum…) sont détaillées dans
[docs/criteres-acceptation.md](docs/criteres-acceptation.md) (section « Hypothèses »).

## Limites et pistes d'amélioration

Volontairement hors du MVP, pour rester dans le temps imparti :

- **Base de données** : H2 en mémoire (les données sont perdues au redémarrage) → PostgreSQL + migrations Flyway ;
- **Fiabilité Kafka** : publication après commit sans garantie si l'application s'arrête juste après → pattern *Outbox* ;
  message invalide → *Dead Letter Topic* ;
- **Plusieurs instances** : la tâche de 2h tourne sur chaque instance (sans risque grâce à l'idempotence) → verrou partagé avec ShedLock ;
- **Volume** : un très grand nombre de comptes → traitement par lots (Spring Batch) ;
- **Rappels** : un seul rappel à J-30 → ajouter J-7 ;
- **Fonctionnel** : historique des opérations, annulation d'une dépense, sécurité de l'API (OAuth2), service de notification.

## Développement assisté par IA

Un agent IA (Claude Code) a été utilisé comme assistant de développement. Les choix (règles métier,
architecture, conventions) et la validation de chaque étape restent ceux du développeur ; l'agent est cadré par :

- [AGENTS.md](AGENTS.md) : consignes pour l'agent (commandes, règles d'architecture, tests, git) ;
  `CLAUDE.md` l'importe pour Claude Code ;
- le harness `.claude/` :
  - `settings.json` : permissions (tests autorisés, commit soumis à validation, `git push` interdit) ;
  - `hooks/run-tests.sh` : hook `Stop` ; si le code a changé, l'agent ne peut pas terminer tant que `./mvnw test` échoue.
