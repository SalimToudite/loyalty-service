package com.carrefour.loyalty.domain;

import static com.carrefour.loyalty.domain.LoyaltyFixtures.RULES;
import static com.carrefour.loyalty.domain.LoyaltyFixtures.euros;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class LoyaltyRulesTest {

	@ParameterizedTest
	@CsvSource({ "0, 0", "0.99, 0", "1, 1", "42.99, 42", "-10, 0" })
	void points_are_earned_on_full_euros_only(String amountPaid, int expectedPoints) {
		assertThat(RULES.pointsEarnedFor(euros(amountPaid))).isEqualTo(expectedPoints);
	}

	@Test
	void one_hundred_points_are_worth_one_euro() {
		assertThat(RULES.valueOf(100)).isEqualByComparingTo("1.00");
		assertThat(RULES.valueOf(1)).isEqualByComparingTo("0.01");
	}

	@Test
	void redeeming_zero_or_negative_points_is_rejected() {
		assertThatThrownBy(() -> RULES.validate(RedemptionRequest.payment(0, "order-1")))
				.isInstanceOf(InvalidRedemptionException.class);
	}

	@Test
	void payment_requires_an_order() {
		assertThatThrownBy(() -> RULES.validate(RedemptionRequest.payment(10, " ")))
				.isInstanceOf(InvalidRedemptionException.class)
				.hasMessageContaining("commande");
	}

	@ParameterizedTest
	@CsvSource({ "400, au moins 500", "550, multiple de 100" })
	void voucher_requires_a_minimum_and_round_amounts(int points, String expectedMessage) {
		assertThatThrownBy(() -> RULES.validate(RedemptionRequest.voucher(points)))
				.isInstanceOf(InvalidRedemptionException.class)
				.hasMessageContaining(expectedMessage);
	}

	@Test
	void valid_voucher_is_accepted() {
		assertThatCode(() -> RULES.validate(RedemptionRequest.voucher(700))).doesNotThrowAnyException();
	}

	@Test
	void donation_to_an_unknown_charity_is_rejected() {
		assertThatThrownBy(() -> RULES.validate(RedemptionRequest.donation(200, "UNKNOWN")))
				.isInstanceOf(InvalidRedemptionException.class)
				.hasMessageContaining("Association inconnue");
	}

	@Test
	void donation_requires_a_minimum() {
		assertThatThrownBy(() -> RULES.validate(RedemptionRequest.donation(50, "CROIX_ROUGE")))
				.isInstanceOf(InvalidRedemptionException.class)
				.hasMessageContaining("au moins 100");
	}
}
