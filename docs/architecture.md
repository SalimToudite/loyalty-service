# Architecture — loyalty-service

Fiche de révision : le domaine métier, puis l'architecture hexagonale du microservice.

## 1. Le domaine en une image

```mermaid
classDiagram
    direction LR
    class LoyaltyAccount {
        <<Compte fidélité — classe centrale>>
        customerId
        lots
        pendingEvents
        earn()
        redeem()
        expirePoints()
        remindExpiringPoints()
        availablePoints()
    }
    class PointLot {
        <<1 lot = 1 achat>>
        purchaseId
        remainingPoints
        expiresAt
        consume()
        expire()
    }
    class LoyaltyRules {
        <<Règles chiffrées — record>>
        1 point / €
        100 points = 1 €
        365 jours
        validate()
    }
    class RedemptionRequest {
        <<Demande>>
        type
        points
    }
    class Redemption {
        <<Résultat — record>>
        value
        reference
    }
    class LoyaltyEvent {
        <<Événement — interface>>
        PointsEarned
        PointsRedeemed
        PointsExpired
        PointsExpiringSoon
    }
    LoyaltyAccount "1" *-- "0..*" PointLot : contient
    LoyaltyAccount ..> LoyaltyRules : applique
    LoyaltyAccount ..> RedemptionRequest : reçoit
    LoyaltyAccount ..> Redemption : renvoie
    LoyaltyAccount ..> LoyaltyEvent : enregistre
```

### Les 4 opérations de LoyaltyAccount

```mermaid
flowchart TD
    subgraph Gagner["earn() — gagner"]
        E1{"Achat déjà crédité ?"} -- oui --> E0["on ignore (CA-03)"]
        E1 -- non --> E2["rules.pointsEarnedFor()<br/>42,99 € → 42 pts"]
        E2 --> E3["nouveau PointLot<br/>expire dans 365 j"]
        E3 --> E4["événement PointsEarned"]
    end
    subgraph Depenser["redeem() — dépenser"]
        R1["1. rules.validate()"] --> R2{"2. solde suffisant ?"}
        R2 -- non --> R0["InsufficientPointsException"]
        R2 -- oui --> R3["3. lot.consume()<br/>du plus ancien au plus récent"]
        R3 --> R4["4. Redemption<br/>+ événement PointsRedeemed"]
    end
    subgraph Nuit["Traitement de 2h du matin"]
        N1["expirePoints()<br/>lot.expire() → PointsExpired"]
        N2["remindExpiringPoints()<br/>à J-30, une seule fois → PointsExpiringSoon"]
    end
```

### Phrases clés pour l'entretien

| Sujet | Phrase |
|---|---|
| Lots | « Les points sont stockés par lot, un par achat, chacun avec sa date d'expiration : c'est ce qui permet le FIFO. » |
| FIFO | « On dépense d'abord les lots qui expirent le plus tôt, le client ne perd jamais de points utilisables. » |
| Idempotence | « Un achat reçu deux fois n'est crédité qu'une fois (vérification du purchaseId), et l'expiration peut tourner deux fois sans effet. » |
| Encapsulation | « Le lot n'a pas de setter : on ne peut modifier ses points que via consume() et expire(), qui respectent les règles. » |
| Expiration temps réel | « Un lot est inutilisable dès sa date d'expiration, même si le traitement de nuit n'est pas passé. » |
| Événements | « Le domaine enregistre des événements ; leur publication sur Kafka est faite à l'extérieur du domaine. » |
| BigDecimal | « Pour l'argent on utilise BigDecimal, pas double, pour éviter les erreurs d'arrondi. » |

## 2. Architecture hexagonale

Le **domaine** est au centre et ne dépend de rien (ni Spring, ni Kafka, ni base de données).
Autour, la couche **application** orchestre les cas d'utilisation.
À l'extérieur, les **adaptateurs** relient le service au monde : à gauche ceux qui **appellent** le service, à droite ceux que le service **appelle**.

```mermaid
flowchart LR
    subgraph Entrants["Adaptateurs entrants (qui nous appellent)"]
        REST["LoyaltyController<br/>REST : payer / bon / don / solde"]
        KIN["PurchaseListener<br/>Kafka : purchases.completed"]
        JOB["ExpirationJob<br/>@Scheduled 2h du matin"]
    end
    subgraph Hexagone["Hexagone"]
        subgraph App["Application"]
            SVC["LoyaltyService<br/>cas d'utilisation + transactions"]
            P1(["Port : LoyaltyAccountRepository"])
            P2(["Port : LoyaltyEventPublisher"])
        end
        subgraph Domaine["Domaine (Java pur)"]
            DOM["LoyaltyAccount · PointLot<br/>LoyaltyRules · LoyaltyEvent"]
        end
    end
    subgraph Sortants["Adaptateurs sortants (qu'on appelle)"]
        JPA["JpaLoyaltyAccountRepository<br/>base H2"]
        KOUT["KafkaEventPublisher<br/>loyalty.events / loyalty.notifications"]
    end
    REST --> SVC
    KIN --> SVC
    JOB --> SVC
    SVC --> DOM
    SVC --> P1
    SVC --> P2
    P1 -. implémenté par .-> JPA
    P2 -. implémenté par .-> KOUT
```

### Rôle de chaque partie

| Partie | Package | Rôle | Exemple |
|---|---|---|---|
| Domaine | `domain` | Les règles métier, en Java pur | `LoyaltyAccount.redeem()` applique le FIFO |
| Application | `application` | Enchaîne les étapes d'un cas d'utilisation : charger le compte, appeler le domaine, sauvegarder, publier | `LoyaltyService.redeem(customerId, request)` |
| Port | `application` | Une **interface** : ce dont l'application a besoin, sans dire comment c'est fait | `LoyaltyAccountRepository.save(account)` |
| Adaptateur entrant | `infrastructure` | Reçoit une demande de l'extérieur et appelle l'application | contrôleur REST, listener Kafka, tâche planifiée |
| Adaptateur sortant | `infrastructure` | Implémente un port avec une vraie technologie | JPA/H2 pour la base, KafkaTemplate pour publier |

**Règle d'or :** les dépendances vont toujours **vers le centre**. Le domaine ne connaît pas l'application, l'application ne connaît pas Kafka ni JPA (elle ne connaît que les ports).

**Pourquoi ?**
1. Les règles métier se testent en quelques millisecondes, sans Spring ni base (42 tests unitaires).
2. Le contrôleur REST et le listener Kafka appellent le même service : une seule source de vérité.
3. Changer H2 pour PostgreSQL, ou Kafka pour autre chose, ne touche qu'un adaptateur.

### Exemple de bout en bout : un achat en caisse

```mermaid
sequenceDiagram
    participant Caisse
    participant Kafka
    participant Listener as PurchaseListener
    participant Service as LoyaltyService
    participant Repo as Repository (JPA)
    participant Compte as LoyaltyAccount
    participant Pub as KafkaEventPublisher
    Caisse->>Kafka: purchases.completed (achat-123, client-42, 42,99 €)
    Kafka->>Listener: message
    Listener->>Service: earnPoints(...)
    Service->>Repo: charger le compte client-42
    Repo-->>Service: LoyaltyAccount
    Service->>Compte: earn("achat-123", 42,99 €)
    Compte-->>Service: 42 points + événement PointsEarned
    Service->>Repo: sauvegarder le compte
    Service->>Pub: publier PointsEarned
    Pub->>Kafka: loyalty.events
```
