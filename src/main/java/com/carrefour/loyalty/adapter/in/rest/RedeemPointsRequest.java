package com.carrefour.loyalty.adapter.in.rest;

import com.carrefour.loyalty.domain.RedemptionRequest;
import com.carrefour.loyalty.domain.RedemptionType;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Corps JSON d'une demande de dépense.
 *
 * Exemples :
 * - {"type":"PAYMENT","points":250,"orderId":"commande-789"}
 * - {"type":"VOUCHER","points":500}
 * - {"type":"DONATION","points":150,"charityId":"RESTOS_DU_COEUR"}
 */
public record RedeemPointsRequest(
		@NotNull RedemptionType type,
		@Positive int points,
		String orderId,
		String charityId) {

	RedemptionRequest toDomain() {
		return switch (type) {
			case PAYMENT -> RedemptionRequest.payment(points, orderId);
			case VOUCHER -> RedemptionRequest.voucher(points);
			case DONATION -> RedemptionRequest.donation(points, charityId);
		};
	}
}
