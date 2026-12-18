package com.tomas.vetclinic.appointment;

import jakarta.validation.constraints.Size;

/**
 * Partial update of the clinical notes: a field that is not sent (null) is left unchanged.
 */
public record ClinicalNotesRequest(
		@Size(max = 4000) String anamnesis,
		@Size(max = 4000) String diagnosis,
		@Size(max = 4000) String examinationNotes) {
}
