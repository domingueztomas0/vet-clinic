package com.tomas.vetclinic.appointment;

public record PrescriptionResponse(
		Long id,
		Long medicationId,
		String medicationName,
		String dosage,
		String frequency,
		int courseDays) {

	static PrescriptionResponse from(Prescription prescription) {
		return new PrescriptionResponse(prescription.getId(), prescription.getMedication().getId(),
				prescription.getMedication().getName(), prescription.getDosage(), prescription.getFrequency(),
				prescription.getCourseDays());
	}
}
