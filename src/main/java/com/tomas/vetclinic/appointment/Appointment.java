package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.common.BaseEntity;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.pet.Pet;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A visit of a pet to a vet. The total and the balance are derived from the line items and the payments, never stored. Adding a child to an inverse collection does not change the appointment row, so the services that edit line
 * items force a version increment through the repository.
 */
@Entity
@Table(name = "appointments",
		indexes = { @Index(name = "idx_appointments_date_time", columnList = "date_time"),
				@Index(name = "idx_appointments_vet", columnList = "vet_id"),
				@Index(name = "idx_appointments_pet", columnList = "pet_id"),
				@Index(name = "idx_appointments_status", columnList = "status") })
public class Appointment extends BaseEntity {

	static final int TEXT_LENGTH = 4000;

	private static final BigDecimal ZERO = new BigDecimal("0.00");

	@Column(name = "date_time", nullable = false)
	private LocalDateTime dateTime;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "pet_id", nullable = false)
	private Pet pet;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "vet_id", nullable = false)
	private Employee vet;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "responsible_admin_id", nullable = false)
	private Employee responsibleAdmin;

	@Column(nullable = false, length = TEXT_LENGTH)
	private String complaint;

	@Column(length = TEXT_LENGTH)
	private String anamnesis;

	@Column(length = TEXT_LENGTH)
	private String diagnosis;

	@Column(length = TEXT_LENGTH)
	private String examinationNotes;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AppointmentStatus status = AppointmentStatus.BOOKED;

	@Column(length = TEXT_LENGTH)
	private String cancellationReason;

	@Version
	private long version;

	@OneToMany(mappedBy = "appointment", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<LineItem> lineItems = new ArrayList<>();

	@OneToMany(mappedBy = "appointment", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<Prescription> prescriptions = new ArrayList<>();

	@OneToMany(mappedBy = "appointment", cascade = { CascadeType.PERSIST, CascadeType.MERGE })
	@OrderBy("id")
	private List<Payment> payments = new ArrayList<>();

	protected Appointment() {
	}

	public Appointment(LocalDateTime dateTime, Pet pet, Employee vet, Employee responsibleAdmin, String complaint) {
		this.dateTime = dateTime;
		this.pet = pet;
		this.vet = vet;
		this.responsibleAdmin = responsibleAdmin;
		this.complaint = complaint;
	}

	public LocalDateTime getDateTime() {
		return dateTime;
	}

	public Pet getPet() {
		return pet;
	}

	public Employee getVet() {
		return vet;
	}

	public Employee getResponsibleAdmin() {
		return responsibleAdmin;
	}

	public String getComplaint() {
		return complaint;
	}

	public String getAnamnesis() {
		return anamnesis;
	}

	public void setAnamnesis(String anamnesis) {
		this.anamnesis = anamnesis;
	}

	public String getDiagnosis() {
		return diagnosis;
	}

	public void setDiagnosis(String diagnosis) {
		this.diagnosis = diagnosis;
	}

	public String getExaminationNotes() {
		return examinationNotes;
	}

	public void setExaminationNotes(String examinationNotes) {
		this.examinationNotes = examinationNotes;
	}

	public AppointmentStatus getStatus() {
		return status;
	}

	/** Package-private: status changes go through the appointment services only. */
	void setStatus(AppointmentStatus status) {
		this.status = status;
	}

	public String getCancellationReason() {
		return cancellationReason;
	}

	void setCancellationReason(String cancellationReason) {
		this.cancellationReason = cancellationReason;
	}

	public long getVersion() {
		return version;
	}

	public List<LineItem> getLineItems() {
		return Collections.unmodifiableList(lineItems);
	}

	public List<Prescription> getPrescriptions() {
		return Collections.unmodifiableList(prescriptions);
	}

	/** Adds a line item for the service, priced at the current price of the service. */
	LineItem addServiceLineItem(ServiceItem service, int quantity, Employee performer) {
		LineItem item = LineItem.ofService(this, service, quantity, performer);
		lineItems.add(item);
		return item;
	}

	/** Adds a line item for the medication, priced at the current sale price of the medication. */
	LineItem addMedicationLineItem(Medication medication, int quantity, Employee performer) {
		LineItem item = LineItem.ofMedication(this, medication, quantity, performer);
		lineItems.add(item);
		return item;
	}

	/** Removes the line item with the given id and returns whether it belonged to this appointment. */
	boolean removeLineItem(Long itemId) {
		return lineItems.removeIf(item -> item.getId().equals(itemId));
	}

	Prescription addPrescription(Medication medication, String dosage, String frequency, int courseDays) {
		Prescription prescription = new Prescription(this, medication, dosage, frequency, courseDays);
		prescriptions.add(prescription);
		return prescription;
	}

	/** Removes the prescription with the given id and returns whether it belonged to this appointment. */
	boolean removePrescription(Long prescriptionId) {
		return prescriptions.removeIf(prescription -> prescription.getId().equals(prescriptionId));
	}

	/** Sum of quantity times unit price over the line items, at scale 2 (zero without line items). */
	public BigDecimal getTotal() {
		return lineItems.stream().map(LineItem::getLineTotal).reduce(ZERO, BigDecimal::add);
	}

	/**
	 * Total minus the sum of the payments, at scale 2. It is negative when line items were removed after the payments
	 * (payments are never deleted); callers compare it with {@code compareTo}.
	 */
	public BigDecimal getBalance() {
		return getTotal().subtract(payments.stream().map(Payment::getAmount).reduce(ZERO, BigDecimal::add));
	}

	public List<Payment> getPayments() {
		return Collections.unmodifiableList(payments);
	}

	/** Adds a payment of the given amount (positive, scale 2) registered on the given day. */
	Payment addPayment(BigDecimal amount, LocalDate date) {
		Payment payment = new Payment(this, amount, date);
		payments.add(payment);
		return payment;
	}
}
