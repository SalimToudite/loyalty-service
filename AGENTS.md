# AGENTS.md

Consignes pour les agents IA qui travaillent sur ce dépôt.

## Le projet

`loyalty-service` : microservice de fidélité Carrefour (Java 25, Spring Boot 4, Kafka, JPA/H2).
Les clients gagnent des points à chaque achat, les dépensent (paiement, bon d'achat, don), et les points expirent
après un an, les plus anciens d'abord.

- Règles métier et critères d'acceptation : `docs/criteres-acceptation.md` (**source de vérité**)
- Architecture : `docs/architecture.md`
- Lancement et tests manuels : `README.md`

## Commandes

| Action | Commande |
|---|---|
| Lancer tous les tests | `./mvnw test` |
| Lancer un test | `./mvnw test -Dtest=LoyaltyAccountTest` |
| Démarrer Kafka + Kafka UI | `docker compose up -d` |
| Lancer l'application | `./mvnw spring-boot:run` |

Une tâche n'est terminée que si `./mvnw test` passe.

## Architecture hexagonale : règles à respecter

| Package | Contenu | Peut dépendre de |
|---|---|---|
| `domain` | Règles métier, Java pur | rien (ni Spring, ni JPA, ni Kafka) |
| `application` | `LoyaltyService` (cas d'utilisation) et ports (interfaces) | `domain` |
| `adapter.in` | REST, listener Kafka, tâche planifiée : appellent `LoyaltyService` | `application`, `domain` |
| `adapter.out` | JPA, publication Kafka : implémentent les ports | `application`, `domain` |
| `config` | Assemblage Spring | tout |

- Une règle métier va **dans le domaine**, jamais dans un adaptateur ni dans le service.
- Les adaptateurs ne font que traduire (JSON, tables, messages) et appeler le service.
- Les entités JPA sont séparées des classes du domaine.

## Tests

- Toute nouvelle règle : un critère d'acceptation dans `docs/criteres-acceptation.md` et un test associé.
- Noms de tests en anglais, en snake_case, qui décrivent le comportement (`cannot_spend_more_than_the_balance`).
- Préférer les fausses implémentations en mémoire (`InMemoryLoyaltyAccountRepository`, `RecordingEventPublisher`) aux mocks.

## Git

- Petits commits au format `type(scope): description` en français (`feat(domain): ...`, `fix(rest): ...`).
- Ne commiter que sur demande, ne jamais pousser : le développeur relit et pousse lui-même.

## Harness

Le dossier `.claude/` encadre l'agent (Claude Code) :

- `settings.json` : permissions (tests et lecture git autorisés, commit soumis à validation, `git push` interdit)
  et hook `Stop` ;
- `hooks/run-tests.sh` : lancé quand l'agent veut terminer ; si du code a changé et que les tests échouent,
  l'agent est bloqué et doit corriger.
