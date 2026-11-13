package com.carrefour.loyalty.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Compte fidélité d'un client : c'est la classe centrale du domaine.
 *
 * Le compte contient la liste des lots de points du client (un lot par achat).
 * TOUTES les opérations sur les points passent par cette classe :
 * - earn()                 : gagner des points après un achat
 * - redeem()               : dépenser des points (paiement, bon d'achat, don)
 * - expirePoints()         : faire expirer les points dont la date est passée
 * - remindExpiringPoints() : prévenir le client que des points vont bientôt expirer
 *
 * Chaque opération enregistre un événement (LoyaltyEvent) : « points gagnés », « points dépensés »...
 * Ces événements serviront ensuite à remplir l'historique et à prévenir les autres services via Kafka.
 */
public class LoyaltyAccount {

	private String customerId;
	private List<PointLot> lots;
	private List<LoyaltyEvent> pendingEvents = new ArrayList<>(); // événements pas encore publiés

	private LoyaltyAccount(String customerId, List<PointLot> lots) {
		if (customerId == null || customerId.isBlank()) {
			throw new IllegalArgumentException("Le numéro de client est obligatoire");
		}
		this.customerId = customerId;
		this.lots = new ArrayList<>(lots);
	}

	/** Ouvre un nouveau compte, sans aucun point (premier achat d'un client). */
	public static LoyaltyAccount open(String customerId) {
		return new LoyaltyAccount(customerId, new ArrayList<>());
	}

	/** Recrée un compte existant à partir des lots lus en base de données. */
	public static LoyaltyAccount restore(String customerId, List<PointLot> lots) {
		return new LoyaltyAccount(customerId, lots);
	}

	// ---------------------------------------------------------------------------------------------
	// GAGNER DES POINTS
	// ---------------------------------------------------------------------------------------------

	/**
	 * Donne des points au client pour un achat : crée un nouveau lot.
	 *
	 * Si cet achat a déjà été crédité (même message reçu deux fois), on ne fait rien (CA-03).
	 * Exemple : 42,99 € payés → lot de 42 points qui expire dans 365 jours.
	 *
	 * @return le nombre de points gagnés (0 si achat déjà crédité ou montant inférieur à 1 €)
	 */
	public int earn(String purchaseId, BigDecimal amountPaid, Instant purchasedAt, LoyaltyRules rules) {
		if (hasEarnedFor(purchaseId)) {
			return 0; // doublon : cet achat a déjà donné des points
		}

		int points = rules.pointsEarnedFor(amountPaid);
		if (points == 0) {
			return 0; // achat de moins de 1 € : pas de lot (CA-04)
		}

		Instant expiresAt = purchasedAt.plus(rules.pointsValidity());
		PointLot lot = PointLot.createForPurchase(purchaseId, points, purchasedAt, expiresAt);
		lots.add(lot);

		pendingEvents.add(new LoyaltyEvent.PointsEarned(customerId, purchaseId, points, expiresAt, purchasedAt));
		return points;
	}

	// ---------------------------------------------------------------------------------------------
	// DÉPENSER DES POINTS
	// ---------------------------------------------------------------------------------------------

	/**
	 * Dépense des points, en prenant d'abord dans les lots qui expirent le plus tôt (CA-05).
	 * Ainsi, le client ne perd jamais des points qu'il aurait pu utiliser.
	 *
	 * Exemple : lot 1 = 100 points (le plus ancien), lot 2 = 50 points. On dépense 120 points :
	 *   → on prend 100 dans le lot 1, puis 20 dans le lot 2. Résultat : lot 1 = 0, lot 2 = 30.
	 */
	public Redemption redeem(RedemptionRequest request, LoyaltyRules rules, Instant now) {
		// 1. Les règles du type de dépense sont-elles respectées ? (minimum pour un bon, association connue...)
		rules.validate(request);

		// 2. Le client a-t-il assez de points ? (CA-09)
		int available = availablePoints(now);
		if (request.getPoints() > available) {
			throw new InsufficientPointsException(request.getPoints(), available);
		}

		// 3. On prend les points lot par lot, du plus ancien au plus récent
		int pointsStillToTake = request.getPoints();
		for (PointLot lot : availableLots(now)) {
			if (pointsStillToTake == 0) {
				break; // on a pris tous les points demandés
			}
			int taken = lot.consume(pointsStillToTake);
			pointsStillToTake = pointsStillToTake - taken;
		}

		// 4. On prépare le résultat selon le type de dépense
		String reference = switch (request.getType()) {
			case PAYMENT -> request.getOrderId();     // numéro de la commande payée
			case VOUCHER -> newVoucherCode();         // code du bon d'achat créé
			case DONATION -> request.getCharityId();  // association qui reçoit le don
		};
		Instant voucherExpiresAt = null; // seul un bon d'achat a une date d'expiration
		if (request.getType() == RedemptionType.VOUCHER) {
			voucherExpiresAt = now.plus(rules.voucher().validity());
		}

		BigDecimal value = rules.valueOf(request.getPoints()); // ex : 250 points → 2,50 €
		Redemption redemption = new Redemption(UUID.randomUUID(), customerId, request.getType(),
				request.getPoints(), value, reference, voucherExpiresAt, now);

		pendingEvents.add(new LoyaltyEvent.PointsRedeemed(customerId, redemption.id(), redemption.type(),
				redemption.points(), redemption.value(), redemption.reference(), now));
		return redemption;
	}

	// ---------------------------------------------------------------------------------------------
	// EXPIRATION
	// ---------------------------------------------------------------------------------------------

	/**
	 * Fait expirer les lots dont la date d'expiration est passée (appelé par le traitement de 2h du matin).
	 * Les lots déjà à zéro sont ignorés : on peut l'appeler deux fois sans rien expirer en double (CA-13).
	 *
	 * @return le nombre total de points perdus
	 */
	public int expirePoints(Instant now) {
		int totalExpired = 0;
		for (PointLot lot : lots) {
			if (lot.hasExpiredPointsAt(now)) {
				totalExpired = totalExpired + lot.expire();
			}
		}

		if (totalExpired > 0) {
			pendingEvents.add(new LoyaltyEvent.PointsExpired(customerId, totalExpired, now));
		}
		return totalExpired;
	}

	/**
	 * Prépare UN rappel « vos points expirent bientôt » qui regroupe tous les lots concernés (CA-17).
	 * Un lot est concerné s'il expire dans moins de 30 jours et n'a pas déjà eu son rappel (CA-16).
	 *
	 * @return le rappel à envoyer, ou Optional.empty() s'il n'y a rien à rappeler
	 */
	public Optional<LoyaltyEvent.PointsExpiringSoon> remindExpiringPoints(Instant now, LoyaltyRules rules) {
		int pointsToRemind = 0;
		Instant earliestExpiry = null; // date d'expiration la plus proche parmi les lots concernés

		for (PointLot lot : availableLots(now)) {
			if (!lot.needsReminder(now, rules.reminderBeforeExpiry())) {
				continue; // expire dans plus de 30 jours, ou rappel déjà envoyé
			}
			lot.markReminded();
			pointsToRemind = pointsToRemind + lot.getRemainingPoints();

			// Les lots sont triés par date d'expiration : le premier lot concerné expire le plus tôt
			if (earliestExpiry == null) {
				earliestExpiry = lot.getExpiresAt();
			}
		}

		if (pointsToRemind == 0) {
			return Optional.empty();
		}
		LoyaltyEvent.PointsExpiringSoon reminder = new LoyaltyEvent.PointsExpiringSoon(
				customerId, pointsToRemind, earliestExpiry, now);
		pendingEvents.add(reminder);
		return Optional.of(reminder);
	}

	// ---------------------------------------------------------------------------------------------
	// CONSULTATION
	// ---------------------------------------------------------------------------------------------

	/** Solde utilisable maintenant : la somme des points des lots non expirés. */
	public int availablePoints(Instant now) {
		return lots.stream()
				.filter(lot -> lot.isAvailableAt(now))      // on garde les lots utilisables
				.mapToInt(PointLot::getRemainingPoints)     // on prend leurs points restants
				.sum();                                     // on additionne
	}

	/** Les lots utilisables, triés du plus proche de l'expiration au plus lointain (ordre de dépense). */
	public List<PointLot> availableLots(Instant now) {
		return lots.stream()
				.filter(lot -> lot.isAvailableAt(now))
				.sorted(Comparator.comparing(PointLot::getExpiresAt)) // le plus ancien en premier
				.toList();
	}

	/** Vrai si un lot existe déjà pour cet achat (détection des doublons, CA-03). */
	public boolean hasEarnedFor(String purchaseId) {
		return lots.stream().anyMatch(lot -> lot.getPurchaseId().equals(purchaseId));
	}

	/**
	 * Renvoie les événements enregistrés depuis le dernier appel, puis vide la liste.
	 * Appelé après chaque opération pour enregistrer l'historique et publier sur Kafka.
	 */
	public List<LoyaltyEvent> pullEvents() {
		List<LoyaltyEvent> events = new ArrayList<>(pendingEvents);
		pendingEvents.clear();
		return events;
	}

	public String getCustomerId() {
		return customerId;
	}

	/** Liste en lecture seule : on ne peut pas ajouter ou retirer un lot depuis l'extérieur. */
	public List<PointLot> getLots() {
		return Collections.unmodifiableList(lots);
	}

	/** Code de bon d'achat aléatoire, par exemple CRF-3F9A1C07B2E4 (impossible à deviner). */
	private static String newVoucherCode() {
		String random = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
		return "CRF-" + random;
	}
}
