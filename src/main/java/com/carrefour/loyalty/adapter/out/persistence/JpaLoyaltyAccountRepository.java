package com.carrefour.loyalty.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.carrefour.loyalty.application.LoyaltyAccountRepository;
import com.carrefour.loyalty.domain.LoyaltyAccount;
import com.carrefour.loyalty.domain.PointLot;

/**
 * Adaptateur de sortie : implémente le port LoyaltyAccountRepository avec JPA (base H2).
 *
 * Son travail : traduire entre le domaine (LoyaltyAccount, PointLot)
 * et les tables (LoyaltyAccountEntity, PointLotEntity).
 */
@Component
public class JpaLoyaltyAccountRepository implements LoyaltyAccountRepository {

	private SpringDataLoyaltyAccountRepository springData;

	public JpaLoyaltyAccountRepository(SpringDataLoyaltyAccountRepository springData) {
		this.springData = springData;
	}

	@Override
	public Optional<LoyaltyAccount> findByCustomerId(String customerId) {
		return springData.findById(customerId).map(this::toDomain);
	}

	@Override
	public void save(LoyaltyAccount account) {
		LoyaltyAccountEntity entity = springData.findById(account.getCustomerId())
				.orElseGet(() -> new LoyaltyAccountEntity(account.getCustomerId()));

		for (PointLot lot : account.getLots()) {
			Optional<PointLotEntity> existing = entity.getLots().stream()
					.filter(lotEntity -> lotEntity.getId().equals(lot.getId()))
					.findFirst();
			if (existing.isPresent()) {
				existing.get().update(lot.getRemainingPoints(), lot.isReminded()); // lot modifié
			} else {
				entity.getLots().add(toEntity(lot)); // nouveau lot (nouvel achat)
			}
		}

		springData.save(entity);
	}

	@Override
	public List<String> findCustomerIdsWithRemainingPoints() {
		return springData.findCustomerIdsWithRemainingPoints();
	}

	private LoyaltyAccount toDomain(LoyaltyAccountEntity entity) {
		List<PointLot> lots = entity.getLots().stream()
				.map(lot -> new PointLot(lot.getId(), lot.getPurchaseId(), lot.getEarnedPoints(),
						lot.getRemainingPoints(), lot.getEarnedAt(), lot.getExpiresAt(), lot.isReminded()))
				.toList();
		return LoyaltyAccount.restore(entity.getCustomerId(), lots);
	}

	private PointLotEntity toEntity(PointLot lot) {
		return new PointLotEntity(lot.getId(), lot.getPurchaseId(), lot.getEarnedPoints(),
				lot.getRemainingPoints(), lot.getEarnedAt(), lot.getExpiresAt(), lot.isReminded());
	}
}
