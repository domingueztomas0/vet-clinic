package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body for creating and fully updating a medication of the price list.
 */
public record MedicationRequest(
		@NotBlank(message = "must not be blank") @Size(max = 64, message = "must be at most 64 characters") String sku,
		@NotBlank(message = "must not be blank") @Size(max = 255, message = "must be at most 255 characters") String name,
		@NotBlank(message = "must not be blank") @Size(max = 100, message = "must be at most 100 characters") String dosageForm,
		@NotNull(message = "must not be null") @DecimalMin(value = "0.00", message = "must be at least 0") @Digits(integer = 10, fraction = 2, message = "must have at most 10 integer digits and 2 decimals") BigDecimal purchasePrice,
		@NotNull(message = "must not be null") @DecimalMin(value = "0.00", message = "must be at least 0") @Digits(integer = 10, fraction = 2, message = "must have at most 10 integer digits and 2 decimals") BigDecimal salePrice) {
}
