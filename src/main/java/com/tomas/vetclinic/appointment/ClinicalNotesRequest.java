package com.tomas.vetclinic.appointment;

import jakarta.validation.constraints.Size;

/** Partial update of the clinical notes: a field left out (null) keeps its current value. */
public record ClinicalNotesRequest(
		@Size(max = Appointment.TEXT_LENGTH, message = "must be at most 4000 characters") String anamnesis,
		@Size(max = Appointment.TEXT_LENGTH, message = "must be at most 4000 characters") String diagnosis,
		@Size(max = Appointment.TEXT_LENGTH, message = "must be at most 4000 characters") String examinationNotes) {
}
