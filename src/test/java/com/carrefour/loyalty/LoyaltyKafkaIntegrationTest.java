package com.carrefour.loyalty;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import com.carrefour.loyalty.adapter.in.scheduler.ExpirationJob;
import com.carrefour.loyalty.application.LoyaltyService;

/**
 * Tests de bout en bout avec un vrai Kafka (embarqué) et la base H2 :
 * achat reçu de la caisse → points crédités → événements publiés sur loyalty.events.
 */
@SpringBootTest
@EmbeddedKafka(topics = { "purchases.completed", "loyalty.events" },
		bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class LoyaltyKafkaIntegrationTest {

	@Autowired
	private KafkaTemplate<String, String> kafkaTemplate;

	@Autowired
	private EmbeddedKafkaBroker embeddedKafka;

	@Autowired
	private LoyaltyService loyaltyService;

	@Autowired
	private ExpirationJob expirationJob;

	private Consumer<String, String> eventsConsumer;

	@BeforeEach
	void subscribeToLoyaltyEvents() {
		Map<String, Object> props = KafkaTestUtils.consumerProps(embeddedKafka, "test-" + System.nanoTime(), true);
		eventsConsumer = new DefaultKafkaConsumerFactory<>(props,
				new StringDeserializer(), new StringDeserializer()).createConsumer();
		embeddedKafka.consumeFromAnEmbeddedTopic(eventsConsumer, "loyalty.events");
	}

	@AfterEach
	void closeConsumer() {
		eventsConsumer.close();
	}

	@Test
	void purchase_message_credits_points_and_publishes_points_earned() {
		sendPurchase("client-42", "achat-123", "42.99", Instant.now());

		ConsumerRecord<String, String> event = waitForEvent("client-42", "PointsEarned");
		assertThat(event.value()).contains("\"purchaseId\":\"achat-123\"", "\"points\":42");
		assertThat(loyaltyService.getBalance("client-42")).isEqualTo(42);
	}

	@Test
	void nightly_job_expires_old_points_and_publishes_points_expired() {
		sendPurchase("client-expire", "achat-ancien", "80", Instant.now().minus(Duration.ofDays(400)));
		waitForEvent("client-expire", "PointsEarned");

		expirationJob.run();

		ConsumerRecord<String, String> event = waitForEvent("client-expire", "PointsExpired");
		assertThat(event.value()).contains("\"points\":80");
	}

	@Test
	void nightly_job_publishes_a_reminder_30_days_before_expiry() {
		sendPurchase("client-rappel", "achat-bientot", "80", Instant.now().minus(Duration.ofDays(340)));
		waitForEvent("client-rappel", "PointsEarned");

		expirationJob.run();

		ConsumerRecord<String, String> event = waitForEvent("client-rappel", "PointsExpiringSoon");
		assertThat(event.value()).contains("\"points\":80");
	}

	private void sendPurchase(String customerId, String purchaseId, String amount, Instant purchasedAt) {
		kafkaTemplate.send("purchases.completed", customerId,
				"{\"purchaseId\":\"" + purchaseId + "\",\"customerId\":\"" + customerId
						+ "\",\"amountPaid\":" + amount + ",\"purchasedAt\":\"" + purchasedAt + "\"}");
	}

	/** Lit loyalty.events jusqu'à recevoir l'événement attendu pour ce client (30 secondes maximum). */
	private ConsumerRecord<String, String> waitForEvent(String customerId, String eventType) {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
		while (Instant.now().isBefore(deadline)) {
			for (ConsumerRecord<String, String> record : eventsConsumer.poll(Duration.ofMillis(500))) {
				String type = new String(record.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8);
				if (record.key().equals(customerId) && type.equals(eventType)) {
					return record;
				}
			}
		}
		throw new AssertionError("Événement " + eventType + " non reçu pour " + customerId);
	}
}
