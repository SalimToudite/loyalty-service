package com.carrefour.loyalty.application;

import java.util.List;

import com.carrefour.loyalty.domain.LoyaltyEvent;

/**
 * Port de sortie : prévenir les autres services de ce qui s'est passé sur un compte.
 *
 * L'implémentation (Kafka) se trouve dans les adaptateurs (package adapter.out).
 * Elle n'envoie les événements qu'une fois la transaction validée en base :
 * on ne doit jamais annoncer des points qui n'ont finalement pas été enregistrés.
 */
public interface LoyaltyEventPublisher {

	void publish(List<LoyaltyEvent> events);
}
