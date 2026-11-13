package com.carrefour.loyalty.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Lot de points : les points gagnés lors d'UN achat.
 *
 * Chaque lot a sa propre date d'expiration. C'est ce qui permet d'appliquer la règle
 * « les points gagnés en premier expirent en premier » : on ne stocke pas un simple total,
 * mais une liste de lots.
 *
 * Exemple : achat de 42,99 € le 10/01/2026 → lot de 42 points qui expire le 10/01/2027.
 */
public class PointLot {

	private UUID id;                  // identifiant technique du lot
	private String purchaseId;        // numéro de l'achat qui a créé ce lot (sert à détecter les doublons)
	private int earnedPoints;         // points gagnés au départ (ne change jamais)
	private int remainingPoints;      // points encore disponibles (diminue quand on dépense ou quand ça expire)
	private Instant earnedAt;         // date de l'achat
	private Instant expiresAt;        // date d'expiration = date de l'achat + durée de validité
	private boolean reminded;         // vrai si le rappel « vos points expirent bientôt » a déjà été envoyé

	public PointLot(UUID id, String purchaseId, int earnedPoints, int remainingPoints,
			Instant earnedAt, Instant expiresAt, boolean reminded) {
		// On refuse de créer un lot incohérent
		if (earnedPoints <= 0) {
			throw new IllegalArgumentException("Un lot doit contenir au moins 1 point");
		}
		if (remainingPoints < 0 || remainingPoints > earnedPoints) {
			throw new IllegalArgumentException("Les points restants doivent être entre 0 et les points gagnés");
		}
		if (!expiresAt.isAfter(earnedAt)) {
			throw new IllegalArgumentException("Un lot doit expirer après la date de l'achat");
		}
		this.id = id;
		this.purchaseId = purchaseId;
		this.earnedPoints = earnedPoints;
		this.remainingPoints = remainingPoints;
		this.earnedAt = earnedAt;
		this.expiresAt = expiresAt;
		this.reminded = reminded;
	}

	/** Crée le lot d'un nouvel achat : tous les points sont disponibles et aucun rappel n'a été envoyé. */
	public static PointLot createForPurchase(String purchaseId, int points, Instant earnedAt, Instant expiresAt) {
		return new PointLot(UUID.randomUUID(), purchaseId, points, points, earnedAt, expiresAt, false);
	}

	/**
	 * Le lot est utilisable s'il reste des points ET que la date d'expiration n'est pas atteinte.
	 * On compare avec l'heure actuelle : un lot expiré n'est plus utilisable, même si le
	 * traitement de 2h du matin ne l'a pas encore mis à zéro (critère CA-10).
	 */
	public boolean isAvailableAt(Instant now) {
		return remainingPoints > 0 && now.isBefore(expiresAt);
	}

	/** Vrai si la date d'expiration est atteinte mais que le lot n'a pas encore été mis à zéro. */
	public boolean hasExpiredPointsAt(Instant now) {
		return remainingPoints > 0 && !now.isBefore(expiresAt);
	}

	/**
	 * Prend des points dans ce lot, sans dépasser ce qu'il contient.
	 * Exemple : lot de 30 points, on en demande 50 → on en prend 30, il en manque encore 20.
	 *
	 * @return le nombre de points réellement pris
	 */
	int consume(int pointsWanted) {
		int taken = Math.min(pointsWanted, remainingPoints);
		remainingPoints = remainingPoints - taken;
		return taken;
	}

	/**
	 * Fait expirer le lot : les points restants sont perdus.
	 * Si le lot est déjà à 0, cela renvoie 0 (on peut l'appeler deux fois sans problème : CA-13).
	 *
	 * @return le nombre de points perdus
	 */
	int expire() {
		int expired = remainingPoints;
		remainingPoints = 0;
		return expired;
	}

	/**
	 * Doit-on envoyer le rappel pour ce lot ?
	 * Oui si le lot expire dans moins de reminderBeforeExpiry (30 jours) et que le rappel
	 * n'a pas déjà été envoyé (CA-16).
	 */
	boolean needsReminder(Instant now, Duration reminderBeforeExpiry) {
		boolean expiresSoon = !expiresAt.isAfter(now.plus(reminderBeforeExpiry));
		return expiresSoon && !reminded;
	}

	void markReminded() {
		reminded = true;
	}

	public UUID getId() {
		return id;
	}

	public String getPurchaseId() {
		return purchaseId;
	}

	public int getEarnedPoints() {
		return earnedPoints;
	}

	public int getRemainingPoints() {
		return remainingPoints;
	}

	public Instant getEarnedAt() {
		return earnedAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public boolean isReminded() {
		return reminded;
	}
}
