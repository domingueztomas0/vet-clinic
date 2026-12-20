package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for registering a payment. The amount must be greater than zero and has at most two decimals.
 */
public record PaymentRequest(
		@NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 10, fraction = 2) BigDecimal amount) {
}
