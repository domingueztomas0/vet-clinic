package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A payment as returned by the API. */
public record PaymentResponse(Long id, BigDecimal amount, LocalDate date) {

	static PaymentResponse from(Payment payment) {
		return new PaymentResponse(payment.getId(), payment.getAmount(), payment.getDate());
	}
}
