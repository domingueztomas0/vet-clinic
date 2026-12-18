package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;

import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A medication from the price list.
 */
@Entity
@Table(name = "medications")
public class Medication extends BaseEntity {

	@Column(nullable = false, unique = true, length = 50)
	private String sku;

	@Column(nullable = false)
	private String name;

	private String dosageForm;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal purchasePrice;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal salePrice;

	protected Medication() {
	}

	public Medication(String sku, String name, String dosageForm, BigDecimal purchasePrice, BigDecimal salePrice) {
		update(sku, name, dosageForm, purchasePrice, salePrice);
	}

	public String getSku() {
		return sku;
	}

	public String getName() {
		return name;
	}

	public String getDosageForm() {
		return dosageForm;
	}

	public BigDecimal getPurchasePrice() {
		return purchasePrice;
	}

	public BigDecimal getSalePrice() {
		return salePrice;
	}

	public void update(String sku, String name, String dosageForm, BigDecimal purchasePrice, BigDecimal salePrice) {
		this.sku = sku;
		this.name = name;
		this.dosageForm = dosageForm;
		this.purchasePrice = purchasePrice;
		this.salePrice = salePrice;
	}
}
