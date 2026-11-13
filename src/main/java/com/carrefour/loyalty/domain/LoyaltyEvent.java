package com.carrefour.loyalty.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Événement : quelque chose qui s'est passé sur un compte fidélité (« 42 points gagnés », « 100 points expirés »...).
 *
 * LoyaltyAccount crée ces événements, puis le service les utilise pour :
 * - remplir l'historique des opérations du client ;
 * - les publier sur Kafka, pour que les autres services soient prévenus
 *   (CRM, statistiques, service de notification qui envoie les emails / push).
 */
public interface LoyaltyEvent {

	String customerId();

	Instant occurredAt();

	/**
	 * Des points ont été gagnés suite à un achat.
	 * Exemple : PointsEarned("client-42", "achat-123", 42, 10/01/2027, 10/01/2026)
	 */
	record PointsEarned(
			String customerId,
			String purchaseId,
			int points,
			Instant expiresAt,
			Instant occurredAt) implements LoyaltyEvent {
	}

	/**
	 * Des points ont été dépensés (paiement, bon d'achat ou don).
	 * reference = numéro de commande, code du bon ou association, comme dans Redemption.
	 */
	record PointsRedeemed(
			String customerId,
			UUID redemptionId,
			RedemptionType type,
			int points,
			BigDecimal value,
			String reference,
			Instant occurredAt) implements LoyaltyEvent {
	}

	/**
	 * Des points ont expiré (traitement de 2h du matin). Ils sont perdus.
	 */
	record PointsExpired(
			String customerId,
			int points,
			Instant occurredAt) implements LoyaltyEvent {
	}

	/**
	 * Rappel : des points vont bientôt expirer. Envoyé au service de notification.
	 *
	 * @param points    total des points concernés (tous les lots regroupés)
	 * @param expiresAt la date d'expiration la plus proche parmi ces lots
	 */
	record PointsExpiringSoon(
			String customerId,
			int points,
			Instant expiresAt,
			Instant occurredAt) implements LoyaltyEvent {
	}
}
