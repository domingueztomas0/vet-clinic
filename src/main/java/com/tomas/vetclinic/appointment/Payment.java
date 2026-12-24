package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.CheckConstraint;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A payment registered against the balance of an appointment. A payment is never edited or deleted (Assumption 11), so
 * the entity has no setters; the amount is positive and has scale 2 (also enforced by a portable check constraint).
 */
@Entity
@Table(name = "payments", indexes = { @Index(name = "idx_payments_appointment", columnList = "appointment_id") },
		check = @CheckConstraint(name = "ck_payments_amount", constraint = "amount > 0"))
public class Payment extends BaseEntity {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "appointment_id", nullable = false)
	private Appointment appointment;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	@Column(name = "payment_date", nullable = false)
	private LocalDate date;

	protected Payment() {
	}

	Payment(Appointment appointment, BigDecimal amount, LocalDate date) {
		this.appointment = appointment;
		this.amount = amount;
		this.date = date;
	}

	public Appointment getAppointment() {
		return appointment;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	/** The day the payment was registered, taken from the application clock (UTC). */
	public LocalDate getDate() {
		return date;
	}
}
