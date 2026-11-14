package com.carrefour.loyalty.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Table point_lot : une ligne par lot de points (donc par achat).
 * Contrainte unique (client, achat) : la base refuse un 2e lot pour le même achat (sécurité en plus, CA-03).
 */
@Entity
@Table(name = "point_lot", uniqueConstraints = @UniqueConstraint(columnNames = { "customer_id", "purchase_id" }))
public class PointLotEntity {

	@Id
	private UUID id;

	@Column(nullable = false)
	private String purchaseId;

	private int earnedPoints;
	private int remainingPoints;

	@Column(nullable = false)
	private Instant earnedAt;

	@Column(nullable = false)
	private Instant expiresAt;

	private boolean reminded;

	protected PointLotEntity() {
	}

	public PointLotEntity(UUID id, String purchaseId, int earnedPoints, int remainingPoints,
			Instant earnedAt, Instant expiresAt, boolean reminded) {
		this.id = id;
		this.purchaseId = purchaseId;
		this.earnedPoints = earnedPoints;
		this.remainingPoints = remainingPoints;
		this.earnedAt = earnedAt;
		this.expiresAt = expiresAt;
		this.reminded = reminded;
	}

	/** Seules ces deux valeurs changent après la création d'un lot. */
	public void update(int remainingPoints, boolean reminded) {
		this.remainingPoints = remainingPoints;
		this.reminded = reminded;
	}

	public UUID getId() {
		return id;
	}

	public String getPurchaseId() {
		return purchaseId;
	}

	public int getEarnedPoints() {
		return earnedPoints;
	}

	public int getRemainingPoints() {
		return remainingPoints;
	}

	public Instant getEarnedAt() {
		return earnedAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public boolean isReminded() {
		return reminded;
	}
}
