package com.carrefour.loyalty.adapter.out.persistence;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Table loyalty_account : une ligne par client, avec ses lots dans la table point_lot. */
@Entity
@Table(name = "loyalty_account")
public class LoyaltyAccountEntity {

	@Id
	private String customerId;

	/**
	 * Verrouillage optimiste : si deux dépenses modifient le même compte en même temps,
	 * la deuxième échoue au lieu d'écraser la première (pas de points dépensés deux fois).
	 */
	@Version
	private Long version;

	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
	@JoinColumn(name = "customer_id", nullable = false)
	private List<PointLotEntity> lots = new ArrayList<>();

	protected LoyaltyAccountEntity() {
	}

	public LoyaltyAccountEntity(String customerId) {
		this.customerId = customerId;
	}

	public String getCustomerId() {
		return customerId;
	}

	public List<PointLotEntity> getLots() {
		return lots;
	}
}
