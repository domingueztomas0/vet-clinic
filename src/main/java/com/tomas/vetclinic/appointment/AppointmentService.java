package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;
import java.util.Set;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.common.BadRequestException;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.SortProperties;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeService;
import com.tomas.vetclinic.employee.Role;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetService;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Booking, retrieval and listing of appointments, with the per-vet access rules of Assumption 9.
 *
 * <p>
 * Every public method returns a response built inside the transaction, so the lazy pet owner can be read even when the
 * pet or owner was soft-deleted.
 */
@Service
public class AppointmentService {

	private static final Set<String> SORTABLE = Set.of("id", "dateTime", "status", "createdAt");

	private final AppointmentRepository appointmentRepository;

	private final PetService petService;

	private final EmployeeService employeeService;

	private final CurrentUser currentUser;

	private final AppointmentStateMachine stateMachine;

	public AppointmentService(AppointmentRepository appointmentRepository, PetService petService,
			EmployeeService employeeService, CurrentUser currentUser, AppointmentStateMachine stateMachine) {
		this.appointmentRepository = appointmentRepository;
		this.petService = petService;
		this.employeeService = employeeService;
		this.currentUser = currentUser;
		this.stateMachine = stateMachine;
	}

	/** Books an appointment for the pet. The current user becomes the responsible admin. */
	@Transactional
	public AppointmentResponse create(CreateAppointmentRequest request) {
		Pet pet = petService.getIncludingDeleted(request.petId());
		if (pet.isDeleted()) {
			throw new ConflictException("Pet " + pet.getId() + " is deleted and cannot get new appointments");
		}
		if (pet.getOwner().isDeleted()) {
			throw new ConflictException("The owner of pet " + pet.getId() + " is deleted and the pet cannot get new appointments");
		}
		Employee vet = employeeService.get(request.vetId());
		if (vet.getRole() != Role.VET) {
			throw new BadRequestException("Employee " + vet.getId() + " is not a veterinarian");
		}
		if (!vet.isActive()) {
			throw new BadRequestException("Veterinarian " + vet.getId() + " is not active");
		}
		Employee admin = employeeService.get(currentUser.id());
		Appointment appointment = new Appointment(request.dateTime(), pet, vet, admin, request.complaint().trim());
		return AppointmentResponse.from(appointmentRepository.saveAndFlush(appointment));
	}

	/** Returns one appointment. A VET may only read their own appointments (403 otherwise). */
	@Transactional(readOnly = true)
	public AppointmentResponse get(Long id) {
		Appointment appointment = find(id);
		if (!currentUser.isAdmin() && !isAssignedVet(appointment)) {
			throw new AccessDeniedException("Appointment " + id + " is assigned to another veterinarian");
		}
		return AppointmentResponse.from(appointment);
	}

	/**
	 * Lists appointments, newest first by default. A VET is always restricted to their own appointments: a
	 * {@code vetId} naming another vet yields an empty page.
	 */
	@Transactional(readOnly = true)
	public Page<AppointmentResponse> list(LocalDateTime from, LocalDateTime to, Long vetId, Long petId,
			AppointmentStatus status, Pageable pageable) {
		SortProperties.validate(pageable, SORTABLE);
		Long effectiveVetId = vetId;
		if (!currentUser.isAdmin()) {
			Long ownId = currentUser.id();
			if (vetId != null && !vetId.equals(ownId)) {
				return Page.empty(pageable);
			}
			effectiveVetId = ownId;
		}
		return appointmentRepository.search(from, to, effectiveVetId, petId, status, pageable)
				.map(AppointmentResponse::from);
	}

	/**
	 * Updates the clinical notes. Checks run in this order: 404 (no such appointment), 403 (not the assigned VET), 400
	 * (no field given), 409 (status does not allow editing).
	 */
	@Transactional
	public AppointmentResponse updateClinicalNotes(Long id, ClinicalNotesRequest request) {
		Appointment appointment = find(id);
		if (!isAssignedVet(appointment)) {
			throw new AccessDeniedException("Only the assigned veterinarian can edit the clinical notes");
		}
		if (request.anamnesis() == null && request.diagnosis() == null && request.examinationNotes() == null) {
			throw new BadRequestException("At least one of anamnesis, diagnosis or examinationNotes must be provided");
		}
		if (!stateMachine.isEditable(appointment.getStatus())) {
			throw new ConflictException("Clinical notes cannot be edited while the appointment is " + appointment.getStatus());
		}
		if (request.anamnesis() != null) {
			appointment.setAnamnesis(normalize(request.anamnesis()));
		}
		if (request.diagnosis() != null) {
			appointment.setDiagnosis(normalize(request.diagnosis()));
		}
		if (request.examinationNotes() != null) {
			appointment.setExaminationNotes(normalize(request.examinationNotes()));
		}
		return AppointmentResponse.from(appointmentRepository.saveAndFlush(appointment));
	}

	private Appointment find(Long id) {
		return appointmentRepository.findById(id)
				.orElseThrow(() -> new NotFoundException("Appointment " + id + " not found"));
	}

	private boolean isAssignedVet(Appointment appointment) {
		return currentUser.role() == Role.VET && appointment.getVet().getId().equals(currentUser.id());
	}

	private String normalize(String value) {
		return value.isBlank() ? null : value.trim();
	}
}
