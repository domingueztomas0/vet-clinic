package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.appointment.statemachine.Transition;
import com.tomas.vetclinic.appointment.statemachine.TransitionContext;
import com.tomas.vetclinic.appointment.statemachine.TransitionKind;
import com.tomas.vetclinic.audit.AuditAction;
import com.tomas.vetclinic.audit.AuditService;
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

	/** Audit entity type of every appointment entry. */
	static final String AUDIT_ENTITY_TYPE = "APPOINTMENT";

	private final AppointmentRepository appointmentRepository;

	private final PetService petService;

	private final EmployeeService employeeService;

	private final CurrentUser currentUser;

	private final AppointmentStateMachine stateMachine;

	private final AuditService auditService;

	public AppointmentService(AppointmentRepository appointmentRepository, PetService petService,
			EmployeeService employeeService, CurrentUser currentUser, AppointmentStateMachine stateMachine,
			AuditService auditService) {
		this.appointmentRepository = appointmentRepository;
		this.petService = petService;
		this.employeeService = employeeService;
		this.currentUser = currentUser;
		this.stateMachine = stateMachine;
		this.auditService = auditService;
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
		return AppointmentResponse.from(findReadable(id));
	}

	/**
	 * Returns the payments of one appointment, oldest first (by id), as a plain list: an appointment has few payments, so
	 * the list is not paginated and has no sort parameter. Same access rule as {@link #get}.
	 */
	@Transactional(readOnly = true)
	public List<PaymentResponse> listPayments(Long id) {
		return findReadable(id).getPayments().stream().map(PaymentResponse::from).toList();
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
	 * The history of one pet: all its appointments, newest first by default, with the clinical notes, line items and
	 * prescriptions of each. The pet is loaded including soft-deleted pets and pets of soft-deleted owners (404 only when
	 * no such pet exists). A VET sees only their own appointments of the pet (Assumption 9), so the page can be empty.
	 * The sort is validated before anything else.
	 */
	@Transactional(readOnly = true)
	public Page<AppointmentResponse> history(Long petId, Pageable pageable) {
		SortProperties.validate(pageable, SORTABLE);
		Pet pet = petService.getIncludingDeleted(petId);
		Long vetId = currentUser.isAdmin() ? null : currentUser.id();
		return appointmentRepository.search(null, null, vetId, pet.getId(), null, pageable)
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

	/**
	 * Moves the appointment to the requested status. Checks run in this order: 404 (no such appointment), 403 (a VET who
	 * is not the assigned vet), then the state machine decides (409 for a missing edge, a wrong role, a failed guard or
	 * a missing reason). Nothing about statuses is decided here: the status change, the cancellation reason and the
	 * single audit entry are applied only after the state machine accepted the transition, in one transaction, so a
	 * rejected or conflicting transition leaves neither a changed status nor an audit row.
	 *
	 * <p>
	 * The change is flushed before the audit entry is written, so a concurrent modification (the {@code @Version} check)
	 * surfaces as an optimistic-lock failure inside this call and is answered with 409.
	 */
	@Transactional
	public AppointmentResponse transition(Long id, TransitionRequest request) {
		Appointment appointment = find(id);
		if (!currentUser.isAdmin() && !isAssignedVet(appointment)) {
			throw new AccessDeniedException("Appointment " + id + " is assigned to another veterinarian");
		}
		String reason = normalize(request.reason());
		AppointmentStatus oldStatus = appointment.getStatus();
		Pet pet = appointment.getPet();
		TransitionContext context = new TransitionContext(currentUser.role(), currentUser.id(),
				appointment.getVet().getId(), reason, appointment.getDiagnosis(), appointment.getBalance(),
				!pet.isDeleted(), !pet.getOwner().isDeleted());

		Transition transition = stateMachine.decide(oldStatus, request.targetStatus(), context);

		appointment.setStatus(request.targetStatus());
		if (transition.kind() == TransitionKind.CANCEL) {
			appointment.setCancellationReason(reason);
		}
		Appointment saved = appointmentRepository.saveAndFlush(appointment);

		AuditAction action = transition.kind() == TransitionKind.ROLLBACK ? AuditAction.STATUS_ROLLBACK
				: AuditAction.STATUS_CHANGE;
		auditService.record(AUDIT_ENTITY_TYPE, saved.getId(), action, oldStatus.name(),
				saved.getStatus().name() + (reason == null ? "" : " (reason: " + reason + ")"));
		return AppointmentResponse.from(saved);
	}

	private Appointment find(Long id) {
		return appointmentRepository.findById(id)
				.orElseThrow(() -> new NotFoundException("Appointment " + id + " not found"));
	}

	/** The appointment, when the current user may read it: an ADMIN, or the assigned VET (403 for any other VET). */
	private Appointment findReadable(Long id) {
		Appointment appointment = find(id);
		if (!currentUser.isAdmin() && !isAssignedVet(appointment)) {
			throw new AccessDeniedException("Appointment " + id + " is assigned to another veterinarian");
		}
		return appointment;
	}

	private boolean isAssignedVet(Appointment appointment) {
		return currentUser.role() == Role.VET && appointment.getVet().getId().equals(currentUser.id());
	}

	private String normalize(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
