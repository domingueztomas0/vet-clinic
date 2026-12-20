package com.tomas.vetclinic.appointment;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for adding a line item. Exactly one of {@code serviceId} and {@code medicationId} is required. The
 * performer defaults to the acting vet.
 */
public record LineItemRequest(
		Long serviceId,
		Long medicationId,
		@NotNull @Min(1) Integer quantity,
		Long performerId) {

	@AssertTrue(message = "exactly one of serviceId and medicationId is required")
	public boolean isExactlyOneTargetGiven() {
		return (serviceId == null) != (medicationId == null);
	}
}
