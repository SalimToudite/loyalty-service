# Critères d'acceptation — Programme de fidélité Carrefour

Le kata ne fournit pas de critères d'acceptation : ils sont définis ici à partir de l'analyse fonctionnelle.
Chaque critère est vérifié par un test automatisé (colonne **Test**).

## Hypothèses (décisions prises faute d'information)

| Sujet | Décision |
|---|---|
| Gain | **1 point par euro entier payé** (42,99 € → 42 points). La partie payée avec des points ne rapporte pas de points. |
| Valeur d'un point | **100 points = 1 €** (1 point = 0,01 €) |
| Durée de validité | **365 jours** à partir de la date de l'achat |
| Rappel | **une notification 30 jours** avant l'expiration |
| Bon d'achat | minimum **500 points**, et un **multiple de 100** (500, 600, 700… mais pas 550). Le bon a donc toujours une valeur ronde (5 €, 6 €, 7 €…). Il est valable **90 jours**. |
| Don | minimum **100 points**, vers une association partenaire : Restos du Cœur, Secours Populaire, Croix-Rouge |

Toutes ces valeurs sont **configurables** (`application.yml`), sans changer le code.

## Le concept clé : le « lot de points »

Les points ne sont pas stockés comme un simple total. Chaque achat crée un **lot** avec sa propre date d'expiration.
C'est ce qui permet de respecter la règle « les points gagnés en premier expirent en premier ».

```mermaid
flowchart LR
    A1["Achat du 10/01<br/>100 €"] --> L1["Lot 1<br/>100 points<br/>expire le 10/01 N+1"]
    A2["Achat du 15/03<br/>50 €"] --> L2["Lot 2<br/>50 points<br/>expire le 15/03 N+1"]
    L1 --> S["Solde disponible<br/>= 150 points"]
    L2 --> S
```

**Exemple de dépense (FIFO : premier arrivé, premier sorti)** : le client dépense 120 points.

| | Avant | Après |
|---|---|---|
| Lot 1 (le plus ancien) | 100 | **0** ← consommé en premier |
| Lot 2 | 50 | **30** |

## US 1 — Gagner et dépenser des points

### Gagner des points

| ID | Critère (Étant donné / Quand / Alors) | Test |
|---|---|---|
| CA-01 | **Étant donné** un client, **quand** il paie 42,99 €, **alors** il gagne 42 points. | `earns_one_point_per_full_euro_paid` |
| CA-02 | **Quand** il gagne des points, **alors** ces points expirent 365 jours après l'achat. | `points_expire_one_year_after_the_purchase` |
| CA-03 | **Étant donné** un client qui a déjà gagné 10 points pour l'achat n°123, **quand** on reçoit **encore** l'achat n°123, **alors** on ne lui redonne pas 10 points : il garde 10 points, pas 20. *(Un même achat peut arriver deux fois, par exemple après une panne réseau.)* | `the_same_purchase_is_credited_only_once` |
| CA-04 | **Quand** un achat fait moins de 1 €, **alors** aucun point n'est gagné. | `a_purchase_below_one_euro_earns_nothing` |

### Dépenser des points (les 3 façons)

| ID | Critère | Test |
|---|---|---|
| CA-05 | **Étant donné** deux lots, **quand** le client dépense des points, **alors** le lot le plus ancien est utilisé en premier. | `points_earned_first_are_spent_first` |
| CA-06 | **Paiement** : **quand** le client paie 250 points sur une commande, **alors** il obtient une réduction de 2,50 €. Une référence de commande est obligatoire. | `payment_converts_points_to_a_discount` |
| CA-07 | **Bon d'achat** : **quand** le client convertit 500 points, **alors** il reçoit un bon de 5 € avec un code unique (`CRF-XXXXXXXXXXXX`) valable 90 jours. Refusé si moins de 500 points ou pas un multiple de 100. | `voucher_gets_a_code_and_an_expiry_date` |
| CA-08 | **Don** : **quand** le client donne 150 points aux Restos du Cœur, **alors** le don est enregistré. Refusé si l'association est inconnue ou si moins de 100 points. | `donation_goes_to_a_known_charity` |
| CA-09 | **Étant donné** un solde de 100 points, **quand** le client veut en dépenser 101, **alors** c'est refusé et le solde reste inchangé. | `cannot_spend_more_than_the_balance` |

## US 2 — Expiration des points et notifications

```mermaid
stateDiagram-v2
    [*] --> Actif : achat (points gagnés)
    Actif --> Actif : dépense partielle
    Actif --> Rappele : J-30 avant expiration<br/>(notification envoyée)
    Actif --> Epuise : tous les points dépensés
    Rappele --> Epuise : tous les points dépensés
    Rappele --> Expire : date d'expiration atteinte<br/>(points restants perdus)
    Epuise --> [*]
    Expire --> [*]
```

> **Traitement automatique d'expiration** : chaque nuit à **2h du matin**, une tâche planifiée parcourt les comptes. Elle met à zéro les lots expirés et envoie les rappels J-30. L'heure est configurable (`loyalty.expiration.cron`).

| ID | Critère | Test |
|---|---|---|
| CA-10 | **Étant donné** un lot qui expire aujourd'hui à 10h, **quand** le client veut le dépenser à 15h, **alors** c'est refusé : les points sont expirés. On compare toujours la date d'expiration avec l'heure actuelle, sans attendre le traitement automatique de 2h du matin. | `expired_points_cannot_be_spent_even_before_the_expiration_job_runs` |
| CA-11 | **Quand** le traitement d'expiration passe, **alors** seuls les lots dont la date est dépassée expirent ; les autres restent intacts. | `expires_only_the_points_past_their_expiry_date` |
| CA-12 | **Étant donné** un lot à moitié dépensé, **quand** il expire, **alors** seul le reste est perdu. | `partially_spent_lots_only_expire_their_remainder` |
| CA-13 | **Étant donné** un lot de 100 points déjà expiré par le traitement de 2h, **quand** le traitement repasse (relancé à la main après une panne, ou lancé par 2 instances du service en même temps), **alors** il ne trouve plus rien à expirer : pas de 2ᵉ événement « 100 points expirés » ni de 2ᵉ ligne dans l'historique. | `running_expiration_twice_expires_nothing_more` |
| CA-14 | **Étant donné** des points qui expirent dans moins de 30 jours, **alors** le client reçoit une notification « vos points expirent bientôt ». | `reminds_thirty_days_before_expiry` |
| CA-15 | **Étant donné** des points qui expirent dans plus de 30 jours, **alors** aucune notification. | `does_not_remind_when_expiry_is_far_away` |
| CA-16 | Le rappel n'est envoyé **qu'une seule fois** par lot, même si le traitement passe tous les jours. | `reminder_is_sent_only_once` |
| CA-17 | **Étant donné** plusieurs lots qui expirent bientôt, **alors** le client reçoit **une seule** notification qui regroupe tous les points concernés. | `groups_all_lots_due_into_one_reminder` |
| CA-18 | **Étant donné** des points déjà dépensés, **alors** aucune notification pour ces points. | `spent_points_are_not_reminded` |

## Vue d'ensemble : le microservice et Kafka

```mermaid
flowchart LR
    Caisse["Caisse / Site e-commerce"] -- "Kafka : purchases.completed" --> LS
    App["Application client"] -- "REST : payer / bon / don" --> LS
    subgraph LS["loyalty-service (notre microservice)"]
        direction TB
        Compte["Compte fidélité<br/>+ lots de points"]
        Job["Traitement nocturne<br/>expiration + rappels"]
    end
    LS -- "Kafka : loyalty.events" --> CRM["CRM / Analytics"]
    LS -- "Kafka : loyalty.events<br/>(PointsExpiringSoon)" --> Notif["Service de notification<br/>(email / push)"]
```

## Modèle du domaine (classes métier)

```mermaid
classDiagram
    class LoyaltyAccount {
        <<Compte fidélité>>
        customerId
        lots : liste de PointLot
        earn() gagner des points
        redeem() dépenser des points
        expirePoints() faire expirer
        remindExpiringPoints() rappeler
        availablePoints() solde disponible
    }
    class PointLot {
        <<Lot de points>>
        purchaseId
        earnedPoints
        remainingPoints
        earnedAt
        expiresAt
        reminded
    }
    class LoyaltyRules {
        <<Règles du programme>>
        pointsPerEuro = 1
        euroPerPoint = 0,01
        pointsValidity = 365 jours
        rappel = 30 jours
        validate()
    }
    class RedemptionRequest {
        <<Demande de dépense>>
        type : PAYMENT / VOUCHER / DONATION
        points
        orderId
        charityId
    }
    class Redemption {
        <<Résultat de la dépense>>
        type
        points
        value en euros
        reference
    }
    class LoyaltyEvent {
        <<Événement>>
        PointsEarned
        PointsRedeemed
        PointsExpired
        PointsExpiringSoon
    }
    LoyaltyAccount "1" *-- "0..*" PointLot : contient
    LoyaltyAccount ..> LoyaltyRules : applique
    LoyaltyAccount ..> RedemptionRequest : reçoit
    LoyaltyAccount ..> Redemption : produit
    LoyaltyAccount ..> LoyaltyEvent : enregistre
```
