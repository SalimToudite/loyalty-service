package com.carrefour.loyalty.application;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.carrefour.loyalty.domain.LoyaltyAccount;

/** Faux repository pour les tests : les comptes sont gardés dans une Map. */
public class InMemoryLoyaltyAccountRepository implements LoyaltyAccountRepository {

	private Map<String, LoyaltyAccount> accounts = new HashMap<>();

	@Override
	public Optional<LoyaltyAccount> findByCustomerId(String customerId) {
		return Optional.ofNullable(accounts.get(customerId));
	}

	@Override
	public void save(LoyaltyAccount account) {
		accounts.put(account.getCustomerId(), account);
	}

	@Override
	public List<String> findCustomerIdsWithRemainingPoints() {
		return accounts.values().stream()
				.filter(account -> account.getLots().stream().anyMatch(lot -> lot.getRemainingPoints() > 0))
				.map(LoyaltyAccount::getCustomerId)
				.toList();
	}
}
