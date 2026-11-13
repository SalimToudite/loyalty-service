package com.carrefour.loyalty.domain;

import static com.carrefour.loyalty.domain.LoyaltyFixtures.CUSTOMER;
import static com.carrefour.loyalty.domain.LoyaltyFixtures.NOW;
import static com.carrefour.loyalty.domain.LoyaltyFixtures.RULES;
import static com.carrefour.loyalty.domain.LoyaltyFixtures.daysAgo;
import static com.carrefour.loyalty.domain.LoyaltyFixtures.euros;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.carrefour.loyalty.domain.LoyaltyEvent.PointsEarned;
import com.carrefour.loyalty.domain.LoyaltyEvent.PointsExpired;
import com.carrefour.loyalty.domain.LoyaltyEvent.PointsExpiringSoon;
import com.carrefour.loyalty.domain.LoyaltyEvent.PointsRedeemed;

class LoyaltyAccountTest {

	private final LoyaltyAccount account = LoyaltyAccount.open(CUSTOMER);

	@Nested
	class EarningPoints {

		@Test
		void earns_one_point_per_full_euro_paid() {
			int earned = account.earn("purchase-1", euros("42.99"), NOW, RULES);

			assertThat(earned).isEqualTo(42);
			assertThat(account.availablePoints(NOW)).isEqualTo(42);
		}

		@Test
		void points_expire_one_year_after_the_purchase() {
			account.earn("purchase-1", euros("10"), NOW, RULES);

			assertThat(account.getLots()).singleElement()
					.satisfies(lot -> assertThat(lot.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(365))));
		}

		@Test
		void the_same_purchase_is_credited_only_once() {
			account.earn("purchase-1", euros("10"), NOW, RULES);
			int secondDelivery = account.earn("purchase-1", euros("10"), NOW, RULES);

			assertThat(secondDelivery).isZero();
			assertThat(account.availablePoints(NOW)).isEqualTo(10);
		}

		@Test
		void a_purchase_below_one_euro_earns_nothing() {
			assertThat(account.earn("purchase-1", euros("0.99"), NOW, RULES)).isZero();
			assertThat(account.getLots()).isEmpty();
			assertThat(account.pullEvents()).isEmpty();
		}

		@Test
		void records_a_points_earned_event() {
			account.earn("purchase-1", euros("25"), NOW, RULES);

			assertThat(account.pullEvents()).singleElement().isInstanceOfSatisfying(PointsEarned.class, event -> {
				assertThat(event.points()).isEqualTo(25);
				assertThat(event.purchaseId()).isEqualTo("purchase-1");
			});
			assertThat(account.pullEvents()).as("events are cleared once pulled").isEmpty();
		}
	}

	@Nested
	class SpendingPoints {

		@Test
		void points_earned_first_are_spent_first() {
			account.earn("old", euros("100"), daysAgo(200), RULES);
			account.earn("recent", euros("100"), daysAgo(10), RULES);

			account.redeem(RedemptionRequest.payment(150, "order-1"), RULES, NOW);

			assertThat(remainingOf("old")).isZero();
			assertThat(remainingOf("recent")).isEqualTo(50);
		}

		@Test
		void payment_converts_points_to_a_discount() {
			account.earn("purchase-1", euros("300"), NOW, RULES);

			Redemption redemption = account.redeem(RedemptionRequest.payment(250, "order-1"), RULES, NOW);

			assertThat(redemption.type()).isEqualTo(RedemptionType.PAYMENT);
			assertThat(redemption.value()).isEqualByComparingTo("2.50");
			assertThat(redemption.reference()).isEqualTo("order-1");
			assertThat(account.availablePoints(NOW)).isEqualTo(50);
		}

		@Test
		void voucher_gets_a_code_and_an_expiry_date() {
			account.earn("purchase-1", euros("600"), NOW, RULES);

			Redemption redemption = account.redeem(RedemptionRequest.voucher(500), RULES, NOW);

			assertThat(redemption.value()).isEqualByComparingTo("5.00");
			assertThat(redemption.reference()).matches("CRF-[0-9A-F]{12}");
			assertThat(redemption.voucherExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(90)));
		}

		@Test
		void donation_goes_to_a_known_charity() {
			account.earn("purchase-1", euros("200"), NOW, RULES);

			Redemption redemption = account.redeem(RedemptionRequest.donation(150, "RESTOS_DU_COEUR"), RULES, NOW);

			assertThat(redemption.type()).isEqualTo(RedemptionType.DONATION);
			assertThat(redemption.reference()).isEqualTo("RESTOS_DU_COEUR");
			assertThat(account.availablePoints(NOW)).isEqualTo(50);
		}

		@Test
		void cannot_spend_more_than_the_balance() {
			account.earn("purchase-1", euros("100"), NOW, RULES);

			assertThatThrownBy(() -> account.redeem(RedemptionRequest.payment(101, "order-1"), RULES, NOW))
					.isInstanceOfSatisfying(InsufficientPointsException.class,
							e -> assertThat(e.available()).isEqualTo(100));
			assertThat(account.availablePoints(NOW)).as("balance untouched").isEqualTo(100);
		}

		@Test
		void expired_points_cannot_be_spent_even_before_the_expiration_job_runs() {
			account.earn("expired", euros("100"), daysAgo(366), RULES);
			account.earn("valid", euros("50"), daysAgo(1), RULES);

			assertThat(account.availablePoints(NOW)).isEqualTo(50);
			assertThatThrownBy(() -> account.redeem(RedemptionRequest.payment(100, "order-1"), RULES, NOW))
					.isInstanceOf(InsufficientPointsException.class);
		}

		@Test
		void records_a_points_redeemed_event() {
			account.earn("purchase-1", euros("100"), NOW, RULES);
			account.pullEvents();

			account.redeem(RedemptionRequest.donation(100, "CROIX_ROUGE"), RULES, NOW);

			assertThat(account.pullEvents()).singleElement().isInstanceOfSatisfying(PointsRedeemed.class, event -> {
				assertThat(event.type()).isEqualTo(RedemptionType.DONATION);
				assertThat(event.points()).isEqualTo(100);
				assertThat(event.value()).isEqualByComparingTo("1.00");
			});
		}
	}

	@Nested
	class ExpiringPoints {

		@Test
		void expires_only_the_points_past_their_expiry_date() {
			account.earn("expired", euros("100"), daysAgo(365), RULES);
			account.earn("valid", euros("40"), daysAgo(364), RULES);
			account.pullEvents();

			int expired = account.expirePoints(NOW);

			assertThat(expired).isEqualTo(100);
			assertThat(remainingOf("expired")).isZero();
			assertThat(remainingOf("valid")).isEqualTo(40);
			assertThat(account.pullEvents()).singleElement().isInstanceOfSatisfying(PointsExpired.class,
					event -> assertThat(event.points()).isEqualTo(100));
		}

		@Test
		void partially_spent_lots_only_expire_their_remainder() {
			account.earn("purchase-1", euros("100"), daysAgo(300), RULES);
			account.redeem(RedemptionRequest.payment(70, "order-1"), RULES, NOW);

			assertThat(account.expirePoints(NOW.plus(Duration.ofDays(70)))).isEqualTo(30);
		}

		@Test
		void running_expiration_twice_expires_nothing_more() {
			account.earn("purchase-1", euros("100"), daysAgo(400), RULES);
			account.expirePoints(NOW);
			account.pullEvents();

			assertThat(account.expirePoints(NOW)).isZero();
			assertThat(account.pullEvents()).isEmpty();
		}
	}

	@Nested
	class ExpiryReminders {

		@Test
		void reminds_thirty_days_before_expiry() {
			account.earn("purchase-1", euros("80"), daysAgo(340), RULES);

			Optional<PointsExpiringSoon> reminder = account.remindExpiringPoints(NOW, RULES);

			assertThat(reminder).hasValueSatisfying(event -> {
				assertThat(event.points()).isEqualTo(80);
				assertThat(event.expiresAt()).isEqualTo(daysAgo(340).plus(Duration.ofDays(365)));
			});
		}

		@Test
		void does_not_remind_when_expiry_is_far_away() {
			account.earn("purchase-1", euros("80"), daysAgo(100), RULES);

			assertThat(account.remindExpiringPoints(NOW, RULES)).isEmpty();
		}

		@Test
		void reminder_is_sent_only_once() {
			account.earn("purchase-1", euros("80"), daysAgo(340), RULES);

			assertThat(account.remindExpiringPoints(NOW, RULES)).isPresent();
			assertThat(account.remindExpiringPoints(NOW.plus(Duration.ofDays(1)), RULES)).isEmpty();
		}

		@Test
		void groups_all_lots_due_into_one_reminder() {
			account.earn("first", euros("30"), daysAgo(350), RULES);
			account.earn("second", euros("20"), daysAgo(340), RULES);
			account.earn("not-due", euros("99"), daysAgo(10), RULES);

			assertThat(account.remindExpiringPoints(NOW, RULES)).hasValueSatisfying(event -> {
				assertThat(event.points()).isEqualTo(50);
				assertThat(event.expiresAt()).as("earliest expiry").isEqualTo(daysAgo(350).plus(Duration.ofDays(365)));
			});
		}

		@Test
		void spent_points_are_not_reminded() {
			account.earn("purchase-1", euros("80"), daysAgo(340), RULES);
			account.redeem(RedemptionRequest.payment(80, "order-1"), RULES, NOW);

			assertThat(account.remindExpiringPoints(NOW, RULES)).isEmpty();
		}

		@Test
		void records_an_expiring_soon_event() {
			account.earn("purchase-1", euros("80"), daysAgo(340), RULES);
			account.pullEvents();

			account.remindExpiringPoints(NOW, RULES);

			assertThat(account.pullEvents()).singleElement().isInstanceOf(PointsExpiringSoon.class);
		}
	}

	private int remainingOf(String purchaseId) {
		return account.getLots().stream()
				.filter(lot -> lot.getPurchaseId().equals(purchaseId))
				.findFirst()
				.orElseThrow()
				.getRemainingPoints();
	}
}
