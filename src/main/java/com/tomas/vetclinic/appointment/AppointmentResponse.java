package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.pet.Pet;

/**
 * Appointment as returned by the API. The pet and owner summaries are plain values, so {@link #from} has to be called
 * inside the transaction that loaded the appointment (the pet's owner, the line items and the prescriptions are lazy).
 */
public record AppointmentResponse(
		Long id,
		LocalDateTime dateTime,
		AppointmentStatus status,
		PetInfo pet,
		OwnerInfo owner,
		EmployeeInfo vet,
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
		long version) {

	public record PetInfo(Long id, String name, String species, boolean deleted) {
	}

	public record OwnerInfo(Long id, String fullName, String phone, boolean deleted) {
	}

	public record EmployeeInfo(Long id, String fullName) {
	}

	/** The same response with another version number. */
	AppointmentResponse withVersion(long newVersion) {
		return new AppointmentResponse(id, dateTime, status, pet, owner, vet, responsibleAdminId, complaint, anamnesis,
				diagnosis, examinationNotes, cancellationReason, total, balance, lineItems, prescriptions, newVersion);
	}

	public static AppointmentResponse from(Appointment appointment) {
		Pet pet = appointment.getPet();
		Employee vet = appointment.getVet();
		return new AppointmentResponse(appointment.getId(), appointment.getDateTime(), appointment.getStatus(),
				new PetInfo(pet.getId(), pet.getName(), pet.getSpecies().name(), pet.isDeleted()),
				new OwnerInfo(pet.getOwner().getId(), pet.getOwner().getFullName(), pet.getOwner().getPhone(),
						pet.getOwner().isDeleted()),
				new EmployeeInfo(vet.getId(), vet.getFullName()), appointment.getResponsibleAdmin().getId(),
				appointment.getComplaint(), appointment.getAnamnesis(), appointment.getDiagnosis(),
				appointment.getExaminationNotes(), appointment.getCancellationReason(), appointment.getTotal(),
				appointment.getBalance(), appointment.getLineItems().stream().map(LineItemResponse::from).toList(),
				appointment.getPrescriptions().stream().map(PrescriptionResponse::from).toList(),
				appointment.getVersion());
	}
}
