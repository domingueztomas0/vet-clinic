package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;

public record MedicationResponse(Long id, String sku, String name, String dosageForm, BigDecimal purchasePrice,
		BigDecimal salePrice) {

	public static MedicationResponse from(Medication medication) {
		return new MedicationResponse(medication.getId(), medication.getSku(), medication.getName(),
				medication.getDosageForm(), medication.getPurchasePrice(), medication.getSalePrice());
	}
}
