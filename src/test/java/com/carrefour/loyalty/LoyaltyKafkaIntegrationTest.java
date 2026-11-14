package com.carrefour.loyalty;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import com.carrefour.loyalty.adapter.in.kafka.PurchaseListener;
import com.carrefour.loyalty.adapter.out.kafka.KafkaEventPublisher;
import com.carrefour.loyalty.application.LoyaltyService;

/**
 * Test de bout en bout avec un vrai Kafka (embarqué) et la base H2 :
 * la caisse envoie un achat → les points sont crédités → l'événement PointsEarned est publié.
 */
@SpringBootTest
@EmbeddedKafka(topics = { PurchaseListener.TOPIC, KafkaEventPublisher.TOPIC },
		bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class LoyaltyKafkaIntegrationTest {

	@Autowired
	private KafkaTemplate<String, String> kafkaTemplate;

	@Autowired
	private EmbeddedKafkaBroker embeddedKafka;

	@Autowired
	private LoyaltyService loyaltyService;

	@Test
	void purchase_message_credits_points_and_publishes_points_earned() {
		Consumer<String, String> eventsConsumer = subscribeToLoyaltyEvents();

		kafkaTemplate.send(PurchaseListener.TOPIC, "client-42", """
				{"purchaseId":"achat-123","customerId":"client-42","amountPaid":42.99,"purchasedAt":"2026-06-01T10:00:00Z"}
				""");

		ConsumerRecord<String, String> event = KafkaTestUtils.getSingleRecord(eventsConsumer,
				KafkaEventPublisher.TOPIC, Duration.ofSeconds(30));
		assertThat(event.key()).isEqualTo("client-42");
		assertThat(new String(event.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8))
				.isEqualTo("PointsEarned");
		assertThat(event.value()).contains("\"purchaseId\":\"achat-123\"", "\"points\":42");

		assertThat(loyaltyService.getBalance("client-42")).isEqualTo(42);
		eventsConsumer.close();
	}

	private Consumer<String, String> subscribeToLoyaltyEvents() {
		Map<String, Object> props = KafkaTestUtils.consumerProps(embeddedKafka, "test-consumer", true);
		Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(props,
				new StringDeserializer(), new StringDeserializer()).createConsumer();
		embeddedKafka.consumeFromAnEmbeddedTopic(consumer, KafkaEventPublisher.TOPIC);
		return consumer;
	}
}
