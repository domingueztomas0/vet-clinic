package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;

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
 * A billed service or medication of an appointment. It references exactly one of the two (also enforced by a check
 * constraint) and carries a copy of the price at the moment it was added, so later price list changes do not affect
 * it.
 */
@Entity
@Table(name = "line_items",
		indexes = @Index(name = "idx_line_item_appointment", columnList = "appointment_id"),
		check = @CheckConstraint(name = "ck_line_item_one_target",
				constraint = "(service_id is not null and medication_id is null) "
						+ "or (service_id is null and medication_id is not null)"))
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

	private LineItem(Appointment appointment, int quantity, BigDecimal unitPrice, Employee performer) {
		this.appointment = appointment;
		this.quantity = quantity;
		this.unitPrice = unitPrice;
		this.performer = performer;
	}

	/** A line item for a service, priced with the current price of the service. */
	static LineItem ofService(Appointment appointment, ServiceItem service, int quantity, Employee performer) {
		LineItem item = new LineItem(appointment, quantity, service.getPrice(), performer);
		item.service = service;
		return item;
	}

	/** A line item for a medication, priced with the current sale price of the medication. */
	static LineItem ofMedication(Appointment appointment, Medication medication, int quantity, Employee performer) {
		LineItem item = new LineItem(appointment, quantity, medication.getSalePrice(), performer);
		item.medication = medication;
		return item;
	}

	/** Quantity times unit price. */
	public BigDecimal getLineTotal() {
		return unitPrice.multiply(BigDecimal.valueOf(quantity));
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
}
