package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.Species;

public record AppointmentResponse(
		Long id,
		LocalDateTime dateTime,
		AppointmentStatus status,
		PetSummary pet,
		VetSummary vet,
		Long responsibleAdminId,
		String complaint,
		String anamnesis,
		String diagnosis,
		String examinationNotes,
		String cancellationReason,
		BigDecimal total,
		BigDecimal balance,
		List<LineItemResponse> lineItems,
		List<PrescriptionResponse> prescriptions,
		List<PaymentResponse> payments,
		Instant createdAt) {

	public record PetSummary(Long id, String name, Species species, Long ownerId) {

		static PetSummary from(Pet pet) {
			return new PetSummary(pet.getId(), pet.getName(), pet.getSpecies(), pet.getOwner().getId());
		}
	}

	public record VetSummary(Long id, String fullName, String specialization) {

		static VetSummary from(Employee vet) {
			return new VetSummary(vet.getId(), vet.getFullName(), vet.getSpecialization());
		}
	}

	public static AppointmentResponse from(Appointment appointment) {
		return new AppointmentResponse(appointment.getId(), appointment.getDateTime(), appointment.getStatus(),
				PetSummary.from(appointment.getPet()), VetSummary.from(appointment.getVet()),
				appointment.getResponsibleAdmin().getId(), appointment.getComplaint(), appointment.getAnamnesis(),
				appointment.getDiagnosis(), appointment.getExaminationNotes(), appointment.getCancellationReason(),
				appointment.getTotal(), appointment.getBalance(),
				appointment.getLineItems().stream().map(LineItemResponse::from).toList(),
				appointment.getPrescriptions().stream().map(PrescriptionResponse::from).toList(),
				appointment.getPayments().stream().map(PaymentResponse::from).toList(),
				appointment.getCreatedAt());
	}
}
