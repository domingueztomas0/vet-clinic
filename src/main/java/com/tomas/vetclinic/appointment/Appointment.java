package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import com.tomas.vetclinic.appointment.statemachine.Transition;
import com.tomas.vetclinic.appointment.statemachine.TransitionKind;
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

import org.hibernate.annotations.BatchSize;

/**
 * The visit of a pet to a vet. The aggregate root of the clinical and billing flow.
 */
@Entity
@Table(name = "appointments", indexes = {
		@Index(name = "idx_appointment_date_time", columnList = "date_time"),
		@Index(name = "idx_appointment_vet", columnList = "vet_id"),
		@Index(name = "idx_appointment_pet", columnList = "pet_id")
})
public class Appointment extends BaseEntity {

	/** The entity type under which changes of an appointment are written to the audit log. */
	static final String AUDIT_ENTITY_TYPE = "APPOINTMENT";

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

	@Column(nullable = false, length = 2000)
	private String complaint;

	@Column(length = 4000)
	private String anamnesis;

	@Column(length = 4000)
	private String diagnosis;

	@Column(length = 4000)
	private String examinationNotes;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private AppointmentStatus status = AppointmentStatus.BOOKED;

	@Column(length = 1000)
	private String cancellationReason;

	@Version
	private Long version;

	@OneToMany(mappedBy = "appointment", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	@BatchSize(size = 50)
	private List<LineItem> lineItems = new ArrayList<>();

	@OneToMany(mappedBy = "appointment", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	@BatchSize(size = 50)
	private List<Prescription> prescriptions = new ArrayList<>();

	@OneToMany(mappedBy = "appointment", cascade = CascadeType.PERSIST)
	@OrderBy("id")
	@BatchSize(size = 50)
	private List<Payment> payments = new ArrayList<>();

	protected Appointment() {
	}

	public Appointment(Pet pet, Employee vet, Employee responsibleAdmin, LocalDateTime dateTime, String complaint) {
		this.pet = pet;
		this.vet = vet;
		this.responsibleAdmin = responsibleAdmin;
		this.dateTime = dateTime;
		this.complaint = complaint;
	}

	/** Updates only the clinical notes that are given (not null). */
	public void updateClinicalNotes(String anamnesis, String diagnosis, String examinationNotes) {
		if (anamnesis != null) {
			this.anamnesis = anamnesis;
		}
		if (diagnosis != null) {
			this.diagnosis = diagnosis;
		}
		if (examinationNotes != null) {
			this.examinationNotes = examinationNotes;
		}
	}

	/**
	 * Applies a status change that the state machine has already accepted. The reason is stored only for a
	 * cancellation.
	 */
	public void applyTransition(Transition transition, String reason) {
		this.status = transition.to();
		if (transition.kind() == TransitionKind.CANCEL) {
			this.cancellationReason = reason;
		}
	}

	/** Adds a line item for a service, priced with the current price of the service. */
	public LineItem addServiceLineItem(ServiceItem service, int quantity, Employee performer) {
		LineItem item = LineItem.ofService(this, service, quantity, performer);
		lineItems.add(item);
		return item;
	}

	/** Adds a line item for a medication, priced with the current sale price of the medication. */
	public LineItem addMedicationLineItem(Medication medication, int quantity, Employee performer) {
		LineItem item = LineItem.ofMedication(this, medication, quantity, performer);
		lineItems.add(item);
		return item;
	}

	public Optional<LineItem> findLineItem(Long itemId) {
		return lineItems.stream().filter(item -> itemId.equals(item.getId())).findFirst();
	}

	public void removeLineItem(LineItem item) {
		lineItems.remove(item);
	}

	public Prescription addPrescription(Medication medication, String dosage, String frequency, int courseDays) {
		Prescription prescription = new Prescription(this, medication, dosage, frequency, courseDays);
		prescriptions.add(prescription);
		return prescription;
	}

	public Optional<Prescription> findPrescription(Long prescriptionId) {
		return prescriptions.stream().filter(prescription -> prescriptionId.equals(prescription.getId())).findFirst();
	}

	public void removePrescription(Prescription prescription) {
		prescriptions.remove(prescription);
	}

	/** The sum of quantity times unit price over all line items. Always computed, never stored. */
	public BigDecimal getTotal() {
		return lineItems.stream().map(LineItem::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add)
				.setScale(2);
	}

	/** Registers a payment. The caller has already checked the status and that the amount fits the balance. */
	public Payment addPayment(BigDecimal amount, LocalDate date) {
		Payment payment = new Payment(this, amount, date);
		payments.add(payment);
		return payment;
	}

	/** The sum of all payments. Always computed, never stored. */
	public BigDecimal getPaid() {
		return payments.stream().map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
	}

	/** The total minus the sum of the payments. Always computed, never stored. */
	public BigDecimal getBalance() {
		return getTotal().subtract(getPaid());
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

	public String getDiagnosis() {
		return diagnosis;
	}

	public String getExaminationNotes() {
		return examinationNotes;
	}

	public AppointmentStatus getStatus() {
		return status;
	}

	public String getCancellationReason() {
		return cancellationReason;
	}

	public Long getVersion() {
		return version;
	}

	public List<LineItem> getLineItems() {
		return Collections.unmodifiableList(lineItems);
	}

	public List<Prescription> getPrescriptions() {
		return Collections.unmodifiableList(prescriptions);
	}

	public List<Payment> getPayments() {
		return Collections.unmodifiableList(payments);
	}
}
