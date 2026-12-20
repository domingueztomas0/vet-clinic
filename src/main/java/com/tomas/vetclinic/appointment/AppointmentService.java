package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.appointment.statemachine.Transition;
import com.tomas.vetclinic.appointment.statemachine.TransitionContext;
import com.tomas.vetclinic.appointment.statemachine.TransitionKind;
import com.tomas.vetclinic.audit.AuditAction;
import com.tomas.vetclinic.audit.AuditService;
import com.tomas.vetclinic.common.BadRequestException;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.EmployeeRole;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppointmentService {

	static final String AUDIT_ENTITY_TYPE = "APPOINTMENT";

	private final AppointmentRepository appointmentRepository;
	private final PetRepository petRepository;
	private final EmployeeRepository employeeRepository;
	private final CurrentUser currentUser;
	private final AppointmentStateMachine stateMachine;
	private final AuditService auditService;

	public AppointmentService(AppointmentRepository appointmentRepository, PetRepository petRepository,
			EmployeeRepository employeeRepository, CurrentUser currentUser, AppointmentStateMachine stateMachine,
			AuditService auditService) {
		this.appointmentRepository = appointmentRepository;
		this.petRepository = petRepository;
		this.employeeRepository = employeeRepository;
		this.currentUser = currentUser;
		this.stateMachine = stateMachine;
		this.auditService = auditService;
	}

	@Transactional
	public AppointmentResponse create(AppointmentRequest request) {
		Pet pet = petRepository.findById(request.petId())
				.orElseThrow(() -> new NotFoundException("Pet " + request.petId() + " not found"));
		if (pet.isDeleted() || pet.getOwner().isDeleted()) {
			throw new ConflictException("Pet " + pet.getId() + " or its owner was deleted and cannot get appointments");
		}
		Employee vet = employeeRepository.findById(request.vetId())
				.orElseThrow(() -> new NotFoundException("Vet " + request.vetId() + " not found"));
		if (vet.getRole() != EmployeeRole.VET || !vet.isActive()) {
			throw new BadRequestException("Employee " + vet.getId() + " is not an active vet");
		}
		Employee admin = employeeRepository.findById(currentUser.id())
				.orElseThrow(() -> new NotFoundException("Employee " + currentUser.id() + " not found"));
		Appointment appointment = new Appointment(pet, vet, admin, request.dateTime(), request.complaint().trim());
		appointmentRepository.save(appointment);
		return AppointmentResponse.from(appointment);
	}

	@Transactional(readOnly = true)
	public AppointmentResponse get(Long id) {
		Appointment appointment = findDetailed(id);
		checkCanRead(appointment);
		return AppointmentResponse.from(appointment);
	}

	@Transactional(readOnly = true)
	public Page<AppointmentResponse> list(LocalDateTime from, LocalDateTime to, Long vetId, Long petId,
			AppointmentStatus status, Pageable pageable) {
		Long effectiveVetId = vetId;
		if (currentUser.role() == EmployeeRole.VET) {
			Long own = currentUser.id();
			if (vetId != null && !vetId.equals(own)) {
				return Page.empty(pageable);
			}
			effectiveVetId = own;
		}
		return appointmentRepository.search(from, to, effectiveVetId, petId, status, pageable)
				.map(AppointmentResponse::from);
	}

	@Transactional
	public AppointmentResponse updateClinicalNotes(Long id, ClinicalNotesRequest request) {
		Appointment appointment = findDetailed(id);
		if (!appointment.getVet().getId().equals(currentUser.id())) {
			throw new AccessDeniedException("Only the assigned vet can edit the clinical notes");
		}
		if (!stateMachine.isEditable(appointment.getStatus())) {
			throw new ConflictException(
					"Clinical notes cannot be edited while the appointment is " + appointment.getStatus());
		}
		appointment.updateClinicalNotes(request.anamnesis(), request.diagnosis(), request.examinationNotes());
		appointmentRepository.flush();
		return AppointmentResponse.from(appointment);
	}

	/**
	 * Moves the appointment to the requested status. A vet who is not assigned gets 403 before anything else. The
	 * state machine decides the rest. The status change and its single audit entry are written in this transaction,
	 * so a rejected transition leaves neither.
	 */
	@Transactional
	public AppointmentResponse transition(Long id, TransitionRequest request) {
		Appointment appointment = findDetailed(id);
		checkCanRead(appointment);

		String reason = normalize(request.reason());
		AppointmentStatus current = appointment.getStatus();
		Pet pet = appointment.getPet();
		TransitionContext context = new TransitionContext(currentUser.role(), currentUser.id(),
				appointment.getVet().getId(), reason, appointment.getDiagnosis(), appointment.getBalance(),
				!pet.isDeleted(), !pet.getOwner().isDeleted());
		Transition transition = stateMachine.decide(current, request.targetStatus(), context);

		appointment.applyTransition(transition, reason);
		appointmentRepository.flush();
		auditService.record(AUDIT_ENTITY_TYPE, appointment.getId(),
				transition.kind() == TransitionKind.ROLLBACK ? AuditAction.STATUS_ROLLBACK : AuditAction.STATUS_CHANGE,
				"status=" + transition.from(),
				"status=" + transition.to() + (reason == null ? "" : "; reason=" + reason));
		return AppointmentResponse.from(appointment);
	}

	private static String normalize(String reason) {
		return reason == null || reason.isBlank() ? null : reason.trim();
	}

	private Appointment findDetailed(Long id) {
		return appointmentRepository.findDetailedById(id)
				.orElseThrow(() -> new NotFoundException("Appointment " + id + " not found"));
	}

	private void checkCanRead(Appointment appointment) {
		if (currentUser.role() == EmployeeRole.VET && !appointment.getVet().getId().equals(currentUser.id())) {
			throw new AccessDeniedException("Appointment belongs to another vet");
		}
	}
}
