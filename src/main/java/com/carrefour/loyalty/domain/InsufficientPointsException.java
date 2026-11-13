package com.carrefour.loyalty.domain;

public class InsufficientPointsException extends LoyaltyException {

	private int requested;
	private int available;

	public InsufficientPointsException(int requested, int available) {
		super("Impossible de dépenser " + requested + " points : seulement " + available + " disponibles");
		this.requested = requested;
		this.available = available;
	}

	public int requested() {
		return requested;
	}

	public int available() {
		return available;
	}
}
