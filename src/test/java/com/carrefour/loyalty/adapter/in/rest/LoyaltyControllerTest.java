package com.carrefour.loyalty.adapter.in.rest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.carrefour.loyalty.application.InMemoryLoyaltyAccountRepository;
import com.carrefour.loyalty.application.LoyaltyService;
import com.carrefour.loyalty.application.RecordingEventPublisher;
import com.carrefour.loyalty.domain.LoyaltyRules;

/**
 * Test de la couche web seule : vrai contrôleur + vrai service, mais repository et publisher en mémoire
 * (pas de base, pas de Kafka).
 */
@WebMvcTest(LoyaltyController.class)
class LoyaltyControllerTest {

	private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");

	@TestConfiguration
	static class TestConfig {

		@Bean
		LoyaltyService loyaltyService() {
			LoyaltyRules rules = new LoyaltyRules(
					1,
					new BigDecimal("0.01"),
					Duration.ofDays(365),
					Duration.ofDays(30),
					new LoyaltyRules.VoucherRules(500, 100, Duration.ofDays(90)),
					new LoyaltyRules.DonationRules(100, Set.of("RESTOS_DU_COEUR")));
			return new LoyaltyService(new InMemoryLoyaltyAccountRepository(), new RecordingEventPublisher(),
					rules, Clock.fixed(NOW, ZoneOffset.UTC));
		}
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private LoyaltyService loyaltyService;

	@BeforeEach
	void givenACustomerWith300Points() {
		loyaltyService.earnPoints("client-42", "achat-1", new BigDecimal("300"), NOW);
	}

	@Test
	void returns_the_balance() throws Exception {
		mockMvc.perform(get("/api/customers/client-42/balance"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.points").value(300));
	}

	@Test
	void pays_an_order_with_points() throws Exception {
		mockMvc.perform(post("/api/customers/client-42/redemptions")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"type":"PAYMENT","points":250,"orderId":"commande-789"}
						"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.value").value(2.50))
				.andExpect(jsonPath("$.reference").value("commande-789"));
	}

	@Test
	void refuses_spending_more_than_the_balance() throws Exception {
		mockMvc.perform(post("/api/customers/client-42/redemptions")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"type":"PAYMENT","points":1000,"orderId":"commande-789"}
						"""))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.detail").value("Impossible de dépenser 1000 points : seulement 300 disponibles"));
	}

	@Test
	void refuses_an_invalid_voucher() throws Exception {
		mockMvc.perform(post("/api/customers/client-42/redemptions")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"type":"VOUCHER","points":250}
						"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	void refuses_a_request_without_type() throws Exception {
		mockMvc.perform(post("/api/customers/client-42/redemptions")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"points":250}
						"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	void unknown_customer_gets_404() throws Exception {
		mockMvc.perform(get("/api/customers/inconnu/balance"))
				.andExpect(status().isNotFound());
	}
}
