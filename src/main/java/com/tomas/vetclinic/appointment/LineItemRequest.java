package com.tomas.vetclinic.appointment;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Adds a service or a medication to an appointment: exactly one of {@code serviceId} and {@code medicationId}. The
 * performer defaults to the acting veterinarian.
 */
public record LineItemRequest(
		Long serviceId,
		Long medicationId,
		@NotNull(message = "is required") @Min(value = 1, message = "must be at least 1") Integer quantity,
		Long performerId) {

	@AssertTrue(message = "exactly one of serviceId and medicationId must be provided")
	public boolean isExactlyOneItemGiven() {
		return (serviceId == null) != (medicationId == null);
	}
}
