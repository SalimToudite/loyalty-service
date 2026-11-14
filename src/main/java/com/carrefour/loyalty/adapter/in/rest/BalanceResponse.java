package com.carrefour.loyalty.adapter.in.rest;

/** Réponse JSON du solde. Exemple : {"customerId":"client-42","points":350} */
public record BalanceResponse(String customerId, int points) {
}
