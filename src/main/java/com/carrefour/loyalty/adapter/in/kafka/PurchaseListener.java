package com.carrefour.loyalty.adapter.in.kafka;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.carrefour.loyalty.application.LoyaltyService;

import tools.jackson.databind.json.JsonMapper;

/**
 * Adaptateur d'entrée : écoute les achats terminés en caisse et crédite les points.
 *
 * Kafka peut livrer le même message deux fois : ce n'est pas un problème,
 * l'achat ne sera crédité qu'une fois (CA-03).
 */
@Component
public class PurchaseListener {

	public static final String TOPIC = "purchases.completed";

	private final LoyaltyService loyaltyService;
	private final JsonMapper jsonMapper;

	public PurchaseListener(LoyaltyService loyaltyService, JsonMapper jsonMapper) {
		this.loyaltyService = loyaltyService;
		this.jsonMapper = jsonMapper;
	}

	@KafkaListener(topics = TOPIC)
	public void onPurchaseCompleted(String message) {
		PurchaseCompletedMessage purchase = jsonMapper.readValue(message, PurchaseCompletedMessage.class);
		loyaltyService.earnPoints(purchase.customerId(), purchase.purchaseId(), purchase.amountPaid(),
				purchase.purchasedAt());
	}
}
