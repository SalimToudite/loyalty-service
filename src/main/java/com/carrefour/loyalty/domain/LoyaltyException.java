package com.carrefour.loyalty.domain;

/** Classe mère des erreurs métier (règle non respectée). */
public abstract class LoyaltyException extends RuntimeException {

	protected LoyaltyException(String message) {
		super(message);
	}
}
