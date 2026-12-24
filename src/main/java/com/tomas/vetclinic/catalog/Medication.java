package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;

import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "medications", indexes = @Index(name = "idx_medications_name", columnList = "name"))
public class Medication extends BaseEntity {

	@Column(nullable = false, unique = true)
	private String sku;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private String dosageForm;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal purchasePrice;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal salePrice;

	protected Medication() {
	}

	public Medication(String sku, String name, String dosageForm, BigDecimal purchasePrice, BigDecimal salePrice) {
		this.sku = sku;
		this.name = name;
		this.dosageForm = dosageForm;
		this.purchasePrice = purchasePrice;
		this.salePrice = salePrice;
	}

	public String getSku() {
		return sku;
	}

	public void setSku(String sku) {
		this.sku = sku;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDosageForm() {
		return dosageForm;
	}

	public void setDosageForm(String dosageForm) {
		this.dosageForm = dosageForm;
	}

	public BigDecimal getPurchasePrice() {
		return purchasePrice;
	}

	public void setPurchasePrice(BigDecimal purchasePrice) {
		this.purchasePrice = purchasePrice;
	}

	public BigDecimal getSalePrice() {
		return salePrice;
	}

	public void setSalePrice(BigDecimal salePrice) {
		this.salePrice = salePrice;
	}
}
