package com.carrefour.loyalty.adapter.out.kafka;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.carrefour.loyalty.application.LoyaltyEventPublisher;
import com.carrefour.loyalty.domain.LoyaltyEvent;

import tools.jackson.databind.json.JsonMapper;

/**
 * Adaptateur de sortie : publie les événements fidélité sur le topic loyalty.events.
 *
 * - clé du message = numéro de client : tous les événements d'un client vont dans la même
 *   partition, donc ils sont lus dans l'ordre ;
 * - en-tête eventType = type d'événement (PointsEarned, PointsExpiringSoon...) : le service de
 *   notification ne garde que les PointsExpiringSoon pour envoyer les rappels.
 */
@Component
public class KafkaEventPublisher implements LoyaltyEventPublisher {

	private KafkaTemplate<String, String> kafkaTemplate;
	private JsonMapper jsonMapper;
	private String topic;

	public KafkaEventPublisher(KafkaTemplate<String, String> kafkaTemplate, JsonMapper jsonMapper,
			@Value("${loyalty.topics.events}") String topic) {
		this.kafkaTemplate = kafkaTemplate;
		this.jsonMapper = jsonMapper;
		this.topic = topic;
	}

	/** Les événements ne partent qu'après la validation en base (afterCommit). */
	@Override
	public void publish(List<LoyaltyEvent> events) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					send(events);
				}
			});
		} else {
			send(events);
		}
	}

	private void send(List<LoyaltyEvent> events) {
		for (LoyaltyEvent event : events) {
			ProducerRecord<String, String> record = new ProducerRecord<>(topic,event.customerId(),
					jsonMapper.writeValueAsString(event));
			record.headers().add("eventType", event.getClass().getSimpleName().getBytes(StandardCharsets.UTF_8));
			kafkaTemplate.send(record);
		}
	}
}
