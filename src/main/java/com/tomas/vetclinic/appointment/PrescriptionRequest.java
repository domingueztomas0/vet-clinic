package com.tomas.vetclinic.appointment;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for adding a prescription.
 */
public record PrescriptionRequest(
		@NotNull Long medicationId,
		@NotBlank @Size(max = 255) String dosage,
		@NotBlank @Size(max = 255) String frequency,
		@NotNull @Min(1) Integer courseDays) {
}
