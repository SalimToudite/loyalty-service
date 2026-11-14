package com.carrefour.loyalty.adapter.in.kafka;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Message envoyé par la caisse sur le topic purchases.completed.
 *
 * Exemple :
 * {"purchaseId":"achat-123","customerId":"client-42","amountPaid":42.99,"purchasedAt":"2026-06-01T10:00:00Z"}
 */
public record PurchaseCompletedMessage(
		String purchaseId,
		String customerId,
		BigDecimal amountPaid,
		Instant purchasedAt) {
}
