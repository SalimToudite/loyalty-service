package com.carrefour.loyalty.application;

import java.util.List;
import java.util.Optional;

import com.carrefour.loyalty.domain.LoyaltyAccount;

/**
 * Port de sortie : stockage des comptes fidélité.
 *
 * L'application dit ce dont elle a besoin, sans dire comment c'est stocké.
 * L'implémentation (JPA / H2) se trouve dans les adaptateurs (package adapter.out).
 */
public interface LoyaltyAccountRepository {

	/** Le compte du client, ou Optional.empty() si le client n'a encore jamais acheté. */
	Optional<LoyaltyAccount> findByCustomerId(String customerId);

	/** Enregistre le compte et tous ses lots (création ou mise à jour). */
	void save(LoyaltyAccount account);

	/** Les clients qui ont encore des points : ceux que le traitement de 2h du matin doit examiner. */
	List<String> findCustomerIdsWithRemainingPoints();
}
