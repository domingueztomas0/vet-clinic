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
 * A payment registered against the balance of an appointment. Payments are never edited or deleted, so the entity has
 * no setters and the appointment never removes one.
 */
@Entity
@Table(name = "payments",
		indexes = @Index(name = "idx_payment_appointment", columnList = "appointment_id"),
		check = @CheckConstraint(name = "ck_payment_amount_positive", constraint = "amount > 0"))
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

	public LocalDate getDate() {
		return date;
	}
}
