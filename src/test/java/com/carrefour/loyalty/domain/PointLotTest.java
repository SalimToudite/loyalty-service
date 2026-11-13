package com.carrefour.loyalty.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PointLotTest {

	private static final Instant ACHAT = Instant.parse("2026-01-10T10:00:00Z");
	private static final Instant EXPIRATION = Instant.parse("2027-01-10T10:00:00Z");

	private PointLot lotDe100Points() {
		return PointLot.createForPurchase("achat-123", 100, ACHAT, EXPIRATION);
	}

	@Test
	@DisplayName("Un nouveau lot a tous ses points disponibles")
	void new_lot_has_all_its_points() {
		PointLot lot = lotDe100Points();

		assertThat(lot.getEarnedPoints()).isEqualTo(100);
		assertThat(lot.getRemainingPoints()).isEqualTo(100);
		assertThat(lot.isReminded()).isFalse();
	}

	@Test
	@DisplayName("On prend des points dans le lot")
	void consume_takes_points_from_the_lot() {
		PointLot lot = lotDe100Points();

		int taken = lot.consume(30);

		assertThat(taken).isEqualTo(30);
		assertThat(lot.getRemainingPoints()).isEqualTo(70);
	}

	@Test
	@DisplayName("On ne peut pas prendre plus que ce que le lot contient")
	void consume_never_takes_more_than_remaining() {
		PointLot lot = lotDe100Points();

		int taken = lot.consume(150);

		assertThat(taken).isEqualTo(100);
		assertThat(lot.getRemainingPoints()).isZero();
	}

	@Test
	@DisplayName("Le lot est utilisable jusqu'à sa date d'expiration, plus après")
	void lot_is_available_until_its_expiry_date() {
		PointLot lot = lotDe100Points();

		assertThat(lot.isAvailableAt(EXPIRATION.minusSeconds(1))).isTrue();
		assertThat(lot.isAvailableAt(EXPIRATION)).isFalse();
	}

	@Test
	@DisplayName("Un lot vide n'est pas utilisable")
	void empty_lot_is_not_available() {
		PointLot lot = lotDe100Points();
		lot.consume(100);

		assertThat(lot.isAvailableAt(ACHAT)).isFalse();
	}

	@Test
	@DisplayName("Expirer un lot le vide, et l'expirer une 2e fois ne fait rien")
	void expire_empties_the_lot_only_once() {
		PointLot lot = lotDe100Points();

		assertThat(lot.expire()).isEqualTo(100);
		assertThat(lot.expire()).isZero();
		assertThat(lot.hasExpiredPointsAt(EXPIRATION)).isFalse();
	}

	@Test
	@DisplayName("Rappel à 30 jours de l'expiration, envoyé une seule fois")
	void reminder_is_needed_30_days_before_expiry_and_sent_once() {
		PointLot lot = lotDe100Points();
		Duration trenteJours = Duration.ofDays(30);

		assertThat(lot.needsReminder(EXPIRATION.minus(Duration.ofDays(31)), trenteJours)).isFalse();
		assertThat(lot.needsReminder(EXPIRATION.minus(Duration.ofDays(20)), trenteJours)).isTrue();

		lot.markReminded();

		assertThat(lot.needsReminder(EXPIRATION.minus(Duration.ofDays(20)), trenteJours)).isFalse();
	}

	@Test
	@DisplayName("On refuse un lot qui expire avant la date de l'achat")
	void refuses_a_lot_expiring_before_the_purchase() {
		assertThatThrownBy(() -> PointLot.createForPurchase("achat-123", 100, EXPIRATION, ACHAT))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
