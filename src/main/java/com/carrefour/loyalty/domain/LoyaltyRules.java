package com.carrefour.loyalty.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.Set;

/**
 * Règles chiffrées du programme de fidélité (voir « Hypothèses » dans docs/criteres-acceptation.md).
 *
 * Les valeurs viennent de application.yml : on peut changer une règle (ex : 2 points par euro)
 * sans toucher au code.
 *
 * @param pointsPerEuro            points gagnés par euro entier payé (1)
 * @param euroPerPoint             valeur d'un point quand on le dépense (0,01 €)
 * @param pointsValidity           durée de validité d'un lot de points (365 jours)
 * @param reminderBeforeExpiry     délai du rappel avant expiration (30 jours)
 * @param voucher                  règles des bons d'achat
 * @param donation                 règles des dons
 */
public record LoyaltyRules(
		int pointsPerEuro,
		BigDecimal euroPerPoint,
		Duration pointsValidity,
		Duration reminderBeforeExpiry,
		VoucherRules voucher,
		DonationRules donation) {

	/**
	 * Règles des bons d'achat.
	 *
	 * @param minPoints  minimum de points pour un bon (500)
	 * @param pointsStep le nombre de points doit être un multiple de cette valeur (100)
	 * @param validity   durée de validité du bon (90 jours)
	 */
	public record VoucherRules(int minPoints, int pointsStep, Duration validity) {
	}

	/**
	 * Règles des dons.
	 *
	 * @param minPoints minimum de points pour un don (100)
	 * @param charities associations partenaires acceptées (RESTOS_DU_COEUR, ...)
	 */
	public record DonationRules(int minPoints, Set<String> charities) {
	}

	/**
	 * Vérifications à la création : on refuse une configuration absurde
	 * (ex : 0 point par euro, ou une validité négative). L'application ne démarre pas si c'est le cas.
	 */
	public LoyaltyRules {
		if (pointsPerEuro <= 0) {
			throw new IllegalArgumentException("pointsPerEuro doit être positif");
		}
		if (euroPerPoint == null || euroPerPoint.signum() <= 0) {
			throw new IllegalArgumentException("euroPerPoint doit être positif");
		}
		if (pointsValidity == null || pointsValidity.isNegative() || pointsValidity.isZero()) {
			throw new IllegalArgumentException("pointsValidity doit être une durée positive");
		}
		if (reminderBeforeExpiry == null || reminderBeforeExpiry.isNegative() || reminderBeforeExpiry.isZero()) {
			throw new IllegalArgumentException("reminderBeforeExpiry doit être une durée positive");
		}
		if (voucher == null || donation == null) {
			throw new IllegalArgumentException("Les règles des bons d'achat et des dons sont obligatoires");
		}
	}

	// ---------------------------------------------------------------------------------------------
	// CALCULS
	// ---------------------------------------------------------------------------------------------

	/**
	 * Points gagnés pour un montant payé : on ne compte que les euros entiers.
	 * Exemple : 42,99 € → 42 points. 0,99 € → 0 point.
	 */
	public int pointsEarnedFor(BigDecimal amountPaid) {
		if (amountPaid == null || amountPaid.signum() <= 0) {
			return 0; // montant vide, nul ou négatif : aucun point
		}
		return amountPaid
				.multiply(BigDecimal.valueOf(pointsPerEuro))
				.setScale(0, RoundingMode.DOWN) // on arrondit vers le bas : 42,99 → 42
				.intValue();
	}

	/**
	 * Valeur en euros d'un nombre de points.
	 * Exemple : 250 points × 0,01 € = 2,50 €.
	 */
	public BigDecimal valueOf(int points) {
		return euroPerPoint
				.multiply(BigDecimal.valueOf(points))
				.setScale(2, RoundingMode.HALF_EVEN); // 2 chiffres après la virgule (centimes)
	}

	// ---------------------------------------------------------------------------------------------
	// VALIDATION D'UNE DÉPENSE
	// ---------------------------------------------------------------------------------------------

	/**
	 * Vérifie les règles propres à chaque façon de dépenser des points.
	 * Lance une InvalidRedemptionException si une règle n'est pas respectée.
	 */
	public void validate(RedemptionRequest request) {
		if (request.getPoints() <= 0) {
			throw new InvalidRedemptionException("Le nombre de points doit être positif");
		}
		switch (request.getType()) {
			case PAYMENT -> validatePayment(request);
			case VOUCHER -> validateVoucher(request);
			case DONATION -> validateDonation(request);
		}
	}

	/** Paiement : le numéro de commande est obligatoire. */
	private void validatePayment(RedemptionRequest request) {
		if (request.getOrderId() == null || request.getOrderId().isBlank()) {
			throw new InvalidRedemptionException("Un paiement avec des points doit indiquer une commande");
		}
	}

	/** Bon d'achat : au moins 500 points, et un multiple de 100 (500, 600... mais pas 550). */
	private void validateVoucher(RedemptionRequest request) {
		if (request.getPoints() < voucher.minPoints()) {
			throw new InvalidRedemptionException("Un bon d'achat nécessite au moins " + voucher.minPoints() + " points");
		}
		if (request.getPoints() % voucher.pointsStep() != 0) { // % = reste de la division : 550 % 100 = 50
			throw new InvalidRedemptionException("Les points d'un bon d'achat doivent être un multiple de " + voucher.pointsStep());
		}
	}

	/** Don : association partenaire connue, et au moins 100 points. */
	private void validateDonation(RedemptionRequest request) {
		if (!donation.charities().contains(request.getCharityId())) {
			throw new InvalidRedemptionException("Association inconnue : " + request.getCharityId());
		}
		if (request.getPoints() < donation.minPoints()) {
			throw new InvalidRedemptionException("Un don nécessite au moins " + donation.minPoints() + " points");
		}
	}
}
