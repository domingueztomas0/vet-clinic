package com.tomas.vetclinic.appointment;

import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.CheckConstraint;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A medication prescribed during an appointment. It is not billed: billing goes through line items. */
@Entity
@Table(name = "prescriptions",
		indexes = { @Index(name = "idx_prescriptions_appointment", columnList = "appointment_id"),
				@Index(name = "idx_prescriptions_medication", columnList = "medication_id") },
		check = @CheckConstraint(name = "ck_prescriptions_course_days", constraint = "course_days >= 1"))
public class Prescription extends BaseEntity {

	static final int TEXT_LENGTH = 255;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "appointment_id", nullable = false)
	private Appointment appointment;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "medication_id", nullable = false)
	private Medication medication;

	@Column(nullable = false, length = TEXT_LENGTH)
	private String dosage;

	@Column(nullable = false, length = TEXT_LENGTH)
	private String frequency;

	@Column(nullable = false)
	private int courseDays;

	protected Prescription() {
	}

	Prescription(Appointment appointment, Medication medication, String dosage, String frequency, int courseDays) {
		this.appointment = appointment;
		this.medication = medication;
		this.dosage = dosage;
		this.frequency = frequency;
		this.courseDays = courseDays;
	}

	public Appointment getAppointment() {
		return appointment;
	}

	public Medication getMedication() {
		return medication;
	}

	public String getDosage() {
		return dosage;
	}

	public String getFrequency() {
		return frequency;
	}

	public int getCourseDays() {
		return courseDays;
	}
}
