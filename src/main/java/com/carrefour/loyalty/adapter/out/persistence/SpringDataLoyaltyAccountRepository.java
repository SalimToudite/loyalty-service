package com.carrefour.loyalty.adapter.out.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface SpringDataLoyaltyAccountRepository extends JpaRepository<LoyaltyAccountEntity, String> {

	@Query("select distinct a.customerId from LoyaltyAccountEntity a join a.lots l where l.remainingPoints > 0")
	List<String> findCustomerIdsWithRemainingPoints();
}
