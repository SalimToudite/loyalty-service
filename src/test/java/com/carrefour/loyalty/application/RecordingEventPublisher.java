package com.carrefour.loyalty.application;

import java.util.ArrayList;
import java.util.List;

import com.carrefour.loyalty.domain.LoyaltyEvent;

/** Faux publisher pour les tests : garde les événements en mémoire pour pouvoir les vérifier. */
public class RecordingEventPublisher implements LoyaltyEventPublisher {

	private List<LoyaltyEvent> published = new ArrayList<>();

	@Override
	public void publish(List<LoyaltyEvent> events) {
		published.addAll(events);
	}

	List<LoyaltyEvent> published() {
		return published;
	}
}
