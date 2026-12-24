package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.common.BaseEntity;
import com.tomas.vetclinic.employee.Employee;

import jakarta.persistence.CheckConstraint;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A billed service or medication of an appointment. Exactly one of {@code service} and {@code medication} is set (also
 * enforced by a portable check constraint), and the unit price is a copy of the price list at the time of adding.
 */
@Entity
@Table(name = "line_items",
		indexes = { @Index(name = "idx_line_items_appointment", columnList = "appointment_id"),
				@Index(name = "idx_line_items_service", columnList = "service_id"),
				@Index(name = "idx_line_items_medication", columnList = "medication_id") },
		check = {
				@CheckConstraint(name = "ck_line_items_one_item",
						constraint = "(service_id is not null and medication_id is null) "
								+ "or (service_id is null and medication_id is not null)"),
				@CheckConstraint(name = "ck_line_items_quantity", constraint = "quantity >= 1") })
public class LineItem extends BaseEntity {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "appointment_id", nullable = false)
	private Appointment appointment;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "service_id")
	private ServiceItem service;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "medication_id")
	private Medication medication;

	@Column(nullable = false)
	private int quantity;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal unitPrice;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "performer_id", nullable = false)
	private Employee performer;

	protected LineItem() {
	}

	private LineItem(Appointment appointment, ServiceItem service, Medication medication, int quantity,
			BigDecimal unitPrice, Employee performer) {
		this.appointment = appointment;
		this.service = service;
		this.medication = medication;
		this.quantity = quantity;
		this.unitPrice = unitPrice;
		this.performer = performer;
	}

	/** A line item for a service, priced at the current price of the service. */
	static LineItem ofService(Appointment appointment, ServiceItem service, int quantity, Employee performer) {
		return new LineItem(appointment, service, null, quantity, service.getPrice(), performer);
	}

	/** A line item for a medication, priced at the current sale price of the medication. */
	static LineItem ofMedication(Appointment appointment, Medication medication, int quantity, Employee performer) {
		return new LineItem(appointment, null, medication, quantity, medication.getSalePrice(), performer);
	}

	public Appointment getAppointment() {
		return appointment;
	}

	public ServiceItem getService() {
		return service;
	}

	public Medication getMedication() {
		return medication;
	}

	public int getQuantity() {
		return quantity;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public Employee getPerformer() {
		return performer;
	}

	/** Quantity times unit price, at scale 2. */
	public BigDecimal getLineTotal() {
		return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
	}
}
