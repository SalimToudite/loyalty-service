package com.carrefour.loyalty.domain;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

final class LoyaltyFixtures {

	static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");
	static final String CUSTOMER = "customer-42";

	static final LoyaltyRules RULES = new LoyaltyRules(
			1,
			new BigDecimal("0.01"),
			Duration.ofDays(365),
			Duration.ofDays(30),
			new LoyaltyRules.VoucherRules(500, 100, Duration.ofDays(90)),
			new LoyaltyRules.DonationRules(100, Set.of("RESTOS_DU_COEUR", "CROIX_ROUGE")));

	private LoyaltyFixtures() {
	}

	static Instant daysAgo(int days) {
		return NOW.minus(Duration.ofDays(days));
	}

	static BigDecimal euros(String amount) {
		return new BigDecimal(amount);
	}
}
