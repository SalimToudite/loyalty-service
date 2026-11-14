package com.carrefour.loyalty.application;

import com.carrefour.loyalty.domain.LoyaltyException;

/** Le client n'a pas de compte fidélité (il n'a encore jamais acheté). */
public class AccountNotFoundException extends LoyaltyException {

	public AccountNotFoundException(String customerId) {
		super("Aucun compte fidélité pour le client " + customerId);
	}
}
