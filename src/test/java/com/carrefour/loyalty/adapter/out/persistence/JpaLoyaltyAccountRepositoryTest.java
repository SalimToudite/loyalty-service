package com.carrefour.loyalty.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.carrefour.loyalty.domain.LoyaltyAccount;
import com.carrefour.loyalty.domain.LoyaltyRules;
import com.carrefour.loyalty.domain.PointLot;
import com.carrefour.loyalty.domain.RedemptionRequest;

@DataJpaTest
@Import(JpaLoyaltyAccountRepository.class)
class JpaLoyaltyAccountRepositoryTest {

	private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");

	private static final LoyaltyRules RULES = new LoyaltyRules(
			1,
			new BigDecimal("0.01"),
			Duration.ofDays(365),
			Duration.ofDays(30),
			new LoyaltyRules.VoucherRules(500, 100, Duration.ofDays(90)),
			new LoyaltyRules.DonationRules(100, Set.of("RESTOS_DU_COEUR")));

	@Autowired
	private JpaLoyaltyAccountRepository repository;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void unknown_customer_has_no_account() {
		assertThat(repository.findByCustomerId("unknown")).isEmpty();
	}

	@Test
	void saves_and_reloads_an_account_with_its_lots() {
		LoyaltyAccount account = LoyaltyAccount.open("customer-42");
		account.earn("purchase-1", new BigDecimal("42.99"), NOW, RULES);

		repository.save(account);
		clearCache();

		LoyaltyAccount reloaded = repository.findByCustomerId("customer-42").orElseThrow();
		PointLot lot = reloaded.getLots().getFirst();
		assertThat(lot.getPurchaseId()).isEqualTo("purchase-1");
		assertThat(lot.getRemainingPoints()).isEqualTo(42);
		assertThat(lot.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(365)));
	}

	@Test
	void saves_spent_points_and_new_lots() {
		LoyaltyAccount account = LoyaltyAccount.open("customer-42");
		account.earn("purchase-1", new BigDecimal("100"), NOW, RULES);
		repository.save(account);
		clearCache();

		LoyaltyAccount reloaded = repository.findByCustomerId("customer-42").orElseThrow();
		reloaded.redeem(RedemptionRequest.payment(30, "order-1"), RULES, NOW);
		reloaded.earn("purchase-2", new BigDecimal("50"), NOW, RULES);
		repository.save(reloaded);
		clearCache();

		LoyaltyAccount afterUpdate = repository.findByCustomerId("customer-42").orElseThrow();
		assertThat(afterUpdate.getLots()).hasSize(2);
		assertThat(afterUpdate.availablePoints(NOW)).isEqualTo(70 + 50);
	}

	@Test
	void finds_only_customers_with_remaining_points() {
		LoyaltyAccount withPoints = LoyaltyAccount.open("with-points");
		withPoints.earn("purchase-1", new BigDecimal("100"), NOW, RULES);
		repository.save(withPoints);

		LoyaltyAccount allSpent = LoyaltyAccount.open("all-spent");
		allSpent.earn("purchase-2", new BigDecimal("100"), NOW, RULES);
		allSpent.redeem(RedemptionRequest.payment(100, "order-1"), RULES, NOW);
		repository.save(allSpent);
		clearCache();

		assertThat(repository.findCustomerIdsWithRemainingPoints()).containsExactly("with-points");
	}

	/** Écrit en base et vide le cache JPA : la lecture suivante relit vraiment la base. */
	private void clearCache() {
		entityManager.flush();
		entityManager.clear();
	}
}
