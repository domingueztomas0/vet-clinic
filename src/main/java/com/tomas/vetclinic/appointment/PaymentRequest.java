package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/** Registers a payment. The amount must be greater than zero, with at most two decimals (scale 2, precision 12). */
public record PaymentRequest(
		@NotNull(message = "is required")
		@DecimalMin(value = "0.00", inclusive = false, message = "must be greater than 0")
		@Digits(integer = 10, fraction = 2, message = "must have at most 10 integer digits and 2 decimals") BigDecimal amount) {
}
