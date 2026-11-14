package com.carrefour.loyalty.adapter.in.rest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.carrefour.loyalty.application.LoyaltyService;
import com.carrefour.loyalty.domain.Redemption;

import jakarta.validation.Valid;

/** Adaptateur d'entrée : API REST utilisée par l'application client (solde, paiement, bon d'achat, don). */
@RestController
@RequestMapping("/api/customers/{customerId}")
public class LoyaltyController {

	private final LoyaltyService loyaltyService;

	public LoyaltyController(LoyaltyService loyaltyService) {
		this.loyaltyService = loyaltyService;
	}

	/** GET /api/customers/client-42/balance */
	@GetMapping("/balance")
	public BalanceResponse getBalance(@PathVariable String customerId) {
		return new BalanceResponse(customerId, loyaltyService.getBalance(customerId));
	}

	/** POST /api/customers/client-42/redemptions */
	@PostMapping("/redemptions")
	@ResponseStatus(HttpStatus.CREATED)
	public Redemption redeem(@PathVariable String customerId, @Valid @RequestBody RedeemPointsRequest request) {
		return loyaltyService.redeem(customerId, request.toDomain());
	}
}
