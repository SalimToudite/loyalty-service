package com.carrefour.loyalty.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Résultat d'une dépense de points réussie : c'est le « ticket » renvoyé au client.
 *
 * Exemples :
 * - paiement : 250 points → 2,50 € de réduction sur la commande "commande-789"
 * - bon      : 500 points → bon de 5 € avec le code "CRF-3F9A1C07B2E4", valable jusqu'au ...
 * - don      : 150 points → 1,50 € donnés à "RESTOS_DU_COEUR"
 *
 * @param id               identifiant unique de cette dépense
 * @param customerId       client concerné
 * @param type             PAYMENT, VOUCHER ou DONATION
 * @param points           nombre de points dépensés
 * @param value            valeur en euros des points dépensés
 * @param reference        numéro de commande (paiement), code du bon (bon d'achat) ou association (don)
 * @param voucherExpiresAt date de fin de validité du bon (null si ce n'est pas un bon d'achat)
 * @param redeemedAt       date de la dépense
 */
public record Redemption(
		UUID id,
		String customerId,
		RedemptionType type,
		int points,
		BigDecimal value,
		String reference,
		Instant voucherExpiresAt,
		Instant redeemedAt) {
}
