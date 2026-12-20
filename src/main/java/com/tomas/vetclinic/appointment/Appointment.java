package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.tomas.vetclinic.appointment.statemachine.Transition;
import com.tomas.vetclinic.appointment.statemachine.TransitionKind;
import com.tomas.vetclinic.common.BaseEntity;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.pet.Pet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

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

	/** Placeholder until line items exist. */
	public BigDecimal getTotal() {
		return BigDecimal.ZERO.setScale(2);
	}

	/** Placeholder until line items and payments exist. */
	public BigDecimal getBalance() {
		return BigDecimal.ZERO.setScale(2);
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
}
