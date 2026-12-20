package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record PaymentResponse(
		Long id,
		BigDecimal amount,
		LocalDate date,
		Instant createdAt) {

	static PaymentResponse from(Payment payment) {
		return new PaymentResponse(payment.getId(), payment.getAmount(), payment.getDate(), payment.getCreatedAt());
	}
}
