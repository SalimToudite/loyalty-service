package com.carrefour.loyalty.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.carrefour.loyalty.domain.InsufficientPointsException;
import com.carrefour.loyalty.domain.LoyaltyEvent.PointsEarned;
import com.carrefour.loyalty.domain.LoyaltyEvent.PointsExpired;
import com.carrefour.loyalty.domain.LoyaltyEvent.PointsExpiringSoon;
import com.carrefour.loyalty.domain.LoyaltyEvent.PointsRedeemed;
import com.carrefour.loyalty.domain.LoyaltyRules;
import com.carrefour.loyalty.domain.Redemption;
import com.carrefour.loyalty.domain.RedemptionRequest;

class LoyaltyServiceTest {

	private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");
	private static final String CUSTOMER = "customer-42";

	private static final LoyaltyRules RULES = new LoyaltyRules(
			1,
			new BigDecimal("0.01"),
			Duration.ofDays(365),
			Duration.ofDays(30),
			new LoyaltyRules.VoucherRules(500, 100, Duration.ofDays(90)),
			new LoyaltyRules.DonationRules(100, Set.of("RESTOS_DU_COEUR")));

	private InMemoryLoyaltyAccountRepository repository = new InMemoryLoyaltyAccountRepository();
	private RecordingEventPublisher publisher = new RecordingEventPublisher();
	private LoyaltyService service = new LoyaltyService(repository, publisher, RULES,
			Clock.fixed(NOW, ZoneOffset.UTC));

	@Test
	void first_purchase_opens_the_account_and_publishes_points_earned() {
		int earned = service.earnPoints(CUSTOMER, "purchase-1", new BigDecimal("42.99"), NOW);

		assertThat(earned).isEqualTo(42);
		assertThat(service.getBalance(CUSTOMER)).isEqualTo(42);
		assertThat(publisher.published()).singleElement().isInstanceOf(PointsEarned.class);
	}

	@Test
	void same_purchase_received_twice_is_credited_and_published_once() {
		service.earnPoints(CUSTOMER, "purchase-1", new BigDecimal("42.99"), NOW);
		int secondTime = service.earnPoints(CUSTOMER, "purchase-1", new BigDecimal("42.99"), NOW);

		assertThat(secondTime).isZero();
		assertThat(service.getBalance(CUSTOMER)).isEqualTo(42);
		assertThat(publisher.published()).hasSize(1);
	}

	@Test
	void redeeming_lowers_the_balance_and_publishes_points_redeemed() {
		service.earnPoints(CUSTOMER, "purchase-1", new BigDecimal("300"), NOW);

		Redemption redemption = service.redeem(CUSTOMER, RedemptionRequest.payment(250, "order-789"));

		assertThat(redemption.value()).isEqualByComparingTo("2.50");
		assertThat(service.getBalance(CUSTOMER)).isEqualTo(50);
		assertThat(publisher.published()).last().isInstanceOf(PointsRedeemed.class);
	}

	@Test
	void refused_redemption_publishes_nothing() {
		service.earnPoints(CUSTOMER, "purchase-1", new BigDecimal("100"), NOW);

		assertThatThrownBy(() -> service.redeem(CUSTOMER, RedemptionRequest.payment(250, "order-789")))
				.isInstanceOf(InsufficientPointsException.class);
		assertThat(service.getBalance(CUSTOMER)).isEqualTo(100);
		assertThat(publisher.published()).hasSize(1); // seulement le PointsEarned
	}

	@Test
	void unknown_customer_cannot_redeem() {
		assertThatThrownBy(() -> service.redeem("unknown", RedemptionRequest.voucher(500)))
				.isInstanceOf(AccountNotFoundException.class)
				.hasMessage("Aucun compte fidélité pour le client unknown");
	}

	@Test
	void nightly_processing_expires_old_points() {
		service.earnPoints(CUSTOMER, "purchase-1", new BigDecimal("80"), NOW.minus(Duration.ofDays(400)));

		service.processExpiration(CUSTOMER);

		assertThat(service.getBalance(CUSTOMER)).isZero();
		assertThat(publisher.published()).last().isInstanceOf(PointsExpired.class);
		assertThat(service.findCustomersWithPoints()).isEmpty();
	}

	@Test
	void nightly_processing_reminds_points_expiring_within_30_days() {
		service.earnPoints(CUSTOMER, "purchase-1", new BigDecimal("80"), NOW.minus(Duration.ofDays(340)));

		service.processExpiration(CUSTOMER);

		assertThat(publisher.published()).last().isInstanceOfSatisfying(PointsExpiringSoon.class,
				reminder -> assertThat(reminder.points()).isEqualTo(80));
	}

	@Test
	void nightly_processing_run_twice_sends_the_reminder_once() {
		service.earnPoints(CUSTOMER, "purchase-1", new BigDecimal("80"), NOW.minus(Duration.ofDays(340)));

		service.processExpiration(CUSTOMER);
		service.processExpiration(CUSTOMER);

		assertThat(publisher.published()).filteredOn(PointsExpiringSoon.class::isInstance).hasSize(1);
	}
}
