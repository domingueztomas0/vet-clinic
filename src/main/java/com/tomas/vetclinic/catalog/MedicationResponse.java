package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;
import java.time.Instant;

public record MedicationResponse(Long id, String sku, String name, String dosageForm, BigDecimal purchasePrice,
		BigDecimal salePrice, Instant createdAt) {

	public static MedicationResponse from(Medication medication) {
		return new MedicationResponse(medication.getId(), medication.getSku(), medication.getName(),
				medication.getDosageForm(), medication.getPurchasePrice(), medication.getSalePrice(),
				medication.getCreatedAt());
	}
}
