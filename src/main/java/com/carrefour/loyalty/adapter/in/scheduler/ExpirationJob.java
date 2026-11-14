package com.carrefour.loyalty.adapter.in.scheduler;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.carrefour.loyalty.application.LoyaltyService;

/**
 * Adaptateur d'entrée : traitement de nuit (2h du matin, heure de Paris).
 * Pour chaque client qui a encore des points : expiration des lots périmés, puis rappel J-30.
 */
@Component
public class ExpirationJob {

	private static final Logger log = LoggerFactory.getLogger(ExpirationJob.class);

	private final LoyaltyService loyaltyService;

	public ExpirationJob(LoyaltyService loyaltyService) {
		this.loyaltyService = loyaltyService;
	}

	@Scheduled(cron = "${loyalty.expiration.cron}", zone = "Europe/Paris")
	public void run() {
		List<String> customerIds = loyaltyService.findCustomersWithPoints();
		int failures = 0;

		for (String customerId : customerIds) {
			try {
				loyaltyService.processExpiration(customerId);
			} catch (RuntimeException e) {
				failures++; // un compte en erreur ne bloque pas les autres
				log.error("Échec du traitement d'expiration pour le client {}", customerId, e);
			}
		}

		log.info("Traitement d'expiration terminé : {} clients traités, {} en erreur", customerIds.size(), failures);
	}
}
