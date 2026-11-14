package com.carrefour.loyalty.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import com.carrefour.loyalty.domain.LoyaltyAccount;
import com.carrefour.loyalty.domain.LoyaltyEvent;
import com.carrefour.loyalty.domain.LoyaltyRules;
import com.carrefour.loyalty.domain.Redemption;
import com.carrefour.loyalty.domain.RedemptionRequest;

/**
 * Cas d'utilisation du programme de fidélité.
 *
 * Chaque méthode suit les mêmes étapes :
 * 1. charger le compte du client
 * 2. appeler le domaine (c'est lui qui applique les règles)
 * 3. sauvegarder le compte
 * 4. publier les événements
 *
 * Chaque méthode est une transaction : soit tout est enregistré, soit rien.
 */
public class LoyaltyService {

	private LoyaltyAccountRepository repository;
	private LoyaltyEventPublisher publisher;
	private LoyaltyRules rules;
	private Clock clock;

	public LoyaltyService(LoyaltyAccountRepository repository, LoyaltyEventPublisher publisher,
			LoyaltyRules rules, Clock clock) {
		this.repository = repository;
		this.publisher = publisher;
		this.rules = rules;
		this.clock = clock;
	}

	/**
	 * Crédite les points d'un achat reçu de la caisse (via Kafka).
	 * Premier achat du client : son compte est ouvert automatiquement.
	 *
	 * @return le nombre de points gagnés (0 si l'achat a déjà été crédité, CA-03)
	 */
	@Transactional
	public int earnPoints(String customerId, String purchaseId, BigDecimal amountPaid, Instant purchasedAt) {
		LoyaltyAccount account = repository.findByCustomerId(customerId)
				.orElseGet(() -> LoyaltyAccount.open(customerId));

		int points = account.earn(purchaseId, amountPaid, purchasedAt, rules);
		if (points == 0) {
			return 0; // achat en double ou de moins de 1 € : rien n'a changé
		}

		saveAndPublish(account);
		return points;
	}

	/** Dépense des points : paiement d'une commande, bon d'achat ou don. */
	@Transactional
	public Redemption redeem(String customerId, RedemptionRequest request) {
		LoyaltyAccount account = loadAccount(customerId);
		Redemption redemption = account.redeem(request, rules, clock.instant());
		saveAndPublish(account);
		return redemption;
	}

	/** Solde utilisable maintenant. */
	@Transactional(readOnly = true)
	public int getBalance(String customerId) {
		return loadAccount(customerId).availablePoints(clock.instant());
	}

	/** Les clients à examiner par le traitement de 2h du matin. */
	@Transactional(readOnly = true)
	public List<String> findCustomersWithPoints() {
		return repository.findCustomerIdsWithRemainingPoints();
	}

	/**
	 * Traitement de 2h du matin pour UN client : expiration des points, puis rappels.
	 * Une transaction par client : si un compte pose problème, les autres sont quand même traités.
	 */
	@Transactional
	public void processExpiration(String customerId) {
		LoyaltyAccount account = loadAccount(customerId);
		Instant now = clock.instant();

		account.expirePoints(now);
		account.remindExpiringPoints(now, rules);

		saveAndPublish(account);
	}

	private LoyaltyAccount loadAccount(String customerId) {
		return repository.findByCustomerId(customerId)
				.orElseThrow(() -> new AccountNotFoundException(customerId));
	}

	private void saveAndPublish(LoyaltyAccount account) {
		repository.save(account);
		List<LoyaltyEvent> events = account.pullEvents();
		if (!events.isEmpty()) {
			publisher.publish(events);
		}
	}
}
