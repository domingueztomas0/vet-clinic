package com.tomas.vetclinic.appointment;

import com.tomas.vetclinic.catalog.Medication;

public record PrescriptionResponse(
		Long id,
		Long medicationId,
		String medicationName,
		String dosage,
		String frequency,
		int courseDays) {

	static PrescriptionResponse from(Prescription prescription) {
		Medication medication = prescription.getMedication();
		return new PrescriptionResponse(prescription.getId(), medication.getId(), medication.getName(),
				prescription.getDosage(), prescription.getFrequency(), prescription.getCourseDays());
	}
}
