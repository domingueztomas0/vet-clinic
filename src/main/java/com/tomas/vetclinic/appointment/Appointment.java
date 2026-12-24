package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.LocalDateTime;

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
 * A visit of a pet to a vet. Line items, prescriptions and payments are added as collections by the increments that
 * introduce those entities; until then {@link #getTotal()} and {@link #getBalance()} are zero.
 */
@Entity
@Table(name = "appointments",
		indexes = { @Index(name = "idx_appointments_date_time", columnList = "date_time"),
				@Index(name = "idx_appointments_vet", columnList = "vet_id"),
				@Index(name = "idx_appointments_pet", columnList = "pet_id"),
				@Index(name = "idx_appointments_status", columnList = "status") })
public class Appointment extends BaseEntity {

	static final int TEXT_LENGTH = 4000;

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

	/** Sum of the line items. Always zero until line items exist. */
	public BigDecimal getTotal() {
		return new BigDecimal("0.00");
	}

	/** Total minus the payments. Always zero until line items and payments exist. */
	public BigDecimal getBalance() {
		return new BigDecimal("0.00");
	}
}
