package com.tomas.vetclinic.appointment;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PrescriptionRequest(
		@NotNull(message = "is required") Long medicationId,
		@NotBlank(message = "must not be blank") @Size(max = Prescription.TEXT_LENGTH, message = "must be at most 255 characters") String dosage,
		@NotBlank(message = "must not be blank") @Size(max = Prescription.TEXT_LENGTH, message = "must be at most 255 characters") String frequency,
		@NotNull(message = "is required") @Min(value = 1, message = "must be at least 1") Integer courseDays) {
}
