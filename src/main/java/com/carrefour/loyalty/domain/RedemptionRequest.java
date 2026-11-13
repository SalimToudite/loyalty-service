package com.carrefour.loyalty.domain;

/**
 * Demande d'un client pour dépenser des points.
 *
 * Trois façons de dépenser (voir {@link RedemptionType}) :
 * - PAYMENT  : payer une commande avec des points → il faut le numéro de commande (orderId)
 * - VOUCHER  : convertir des points en bon d'achat → rien de plus
 * - DONATION : donner des points à une association → il faut l'association (charityId)
 *
 * On crée une demande avec les méthodes payment(), voucher() ou donation(),
 * ce qui évite d'oublier un champ ou d'en remplir un inutile.
 */
public class RedemptionRequest {

	private RedemptionType type;
	private int points;
	private String orderId;   // rempli seulement pour un paiement
	private String charityId; // rempli seulement pour un don

	private RedemptionRequest(RedemptionType type, int points, String orderId, String charityId) {
		this.type = type;
		this.points = points;
		this.orderId = orderId;
		this.charityId = charityId;
	}

	/** Exemple : payment(250, "commande-789") → 2,50 € de réduction sur la commande 789. */
	public static RedemptionRequest payment(int points, String orderId) {
		return new RedemptionRequest(RedemptionType.PAYMENT, points, orderId, null);
	}

	/** Exemple : voucher(500) → un bon d'achat de 5 €. */
	public static RedemptionRequest voucher(int points) {
		return new RedemptionRequest(RedemptionType.VOUCHER, points, null, null);
	}

	/** Exemple : donation(150, "RESTOS_DU_COEUR") → don de 1,50 € aux Restos du Cœur. */
	public static RedemptionRequest donation(int points, String charityId) {
		return new RedemptionRequest(RedemptionType.DONATION, points, null, charityId);
	}

	public RedemptionType getType() {
		return type;
	}

	public int getPoints() {
		return points;
	}

	public String getOrderId() {
		return orderId;
	}

	public String getCharityId() {
		return charityId;
	}
}
