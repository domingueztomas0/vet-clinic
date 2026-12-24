package com.tomas.vetclinic.appointment;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.audit.AuditAction;
import com.tomas.vetclinic.audit.AuditService;
import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.MedicationService;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.catalog.ServiceItemService;
import com.tomas.vetclinic.common.BadRequestException;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeService;
import com.tomas.vetclinic.employee.Role;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Line items and prescriptions of an appointment, edited by the assigned veterinarian only. Every method checks in this
 * order: 404 (no such appointment), 403 (not the assigned vet), 409 (the state machine says the appointment is not
 * editable), then the lookups of the referenced rows (404 for a missing service, medication, line item or prescription,
 * 400 for an invalid performer). Bean Validation (400) runs before the service is called.
 *
 * <p>
 * The appointment is loaded with a forced version increment, so a concurrent transition or payment on the same
 * appointment fails with an optimistic-lock error (409) instead of silently overtaking the edit. Each line item change
 * writes exactly one audit entry in the same transaction; prescriptions change no amount and write none (Assumption 13).
 */
@Service
public class AppointmentItemService {

	private final AppointmentRepository appointmentRepository;

	private final ServiceItemService serviceItemService;

	private final MedicationService medicationService;

	private final EmployeeService employeeService;

	private final CurrentUser currentUser;

	private final AppointmentStateMachine stateMachine;

	private final AuditService auditService;

	public AppointmentItemService(AppointmentRepository appointmentRepository, ServiceItemService serviceItemService,
			MedicationService medicationService, EmployeeService employeeService, CurrentUser currentUser,
			AppointmentStateMachine stateMachine, AuditService auditService) {
		this.appointmentRepository = appointmentRepository;
		this.serviceItemService = serviceItemService;
		this.medicationService = medicationService;
		this.employeeService = employeeService;
		this.currentUser = currentUser;
		this.stateMachine = stateMachine;
		this.auditService = auditService;
	}

	@Transactional
	public AppointmentResponse addLineItem(Long appointmentId, LineItemRequest request) {
		Appointment appointment = loadEditable(appointmentId, "Line items");
		boolean hasService = request.serviceId() != null;
		boolean hasMedication = request.medicationId() != null;
		if (hasService == hasMedication) {
			throw new BadRequestException("Exactly one of serviceId and medicationId must be provided");
		}
		ServiceItem service = hasService ? serviceItemService.get(request.serviceId()) : null;
		Medication medication = hasMedication ? medicationService.get(request.medicationId()) : null;
		Employee performer = resolvePerformer(request.performerId());

		String oldValue = AuditValues.totals(appointment.getTotal(), appointment.getBalance());
		if (hasService) {
			appointment.addServiceLineItem(service, request.quantity(), performer);
		}
		else {
			appointment.addMedicationLineItem(medication, request.quantity(), performer);
		}
		return saveAndAudit(appointment, AuditAction.LINE_ITEM_ADDED, oldValue);
	}

	@Transactional
	public AppointmentResponse removeLineItem(Long appointmentId, Long itemId) {
		Appointment appointment = loadEditable(appointmentId, "Line items");
		String oldValue = AuditValues.totals(appointment.getTotal(), appointment.getBalance());
		if (!appointment.removeLineItem(itemId)) {
			throw new NotFoundException("Line item " + itemId + " not found in appointment " + appointmentId);
		}
		return saveAndAudit(appointment, AuditAction.LINE_ITEM_REMOVED, oldValue);
	}

	@Transactional
	public AppointmentResponse addPrescription(Long appointmentId, PrescriptionRequest request) {
		Appointment appointment = loadEditable(appointmentId, "Prescriptions");
		Medication medication = medicationService.get(request.medicationId());
		appointment.addPrescription(medication, request.dosage().trim(), request.frequency().trim(),
				request.courseDays());
		return respond(appointmentRepository.saveAndFlush(appointment));
	}

	@Transactional
	public AppointmentResponse removePrescription(Long appointmentId, Long prescriptionId) {
		Appointment appointment = loadEditable(appointmentId, "Prescriptions");
		if (!appointment.removePrescription(prescriptionId)) {
			throw new NotFoundException(
					"Prescription " + prescriptionId + " not found in appointment " + appointmentId);
		}
		return respond(appointmentRepository.saveAndFlush(appointment));
	}

	/** Flushes the change, then writes the audit entry with the totals before and after (same transaction). */
	private AppointmentResponse saveAndAudit(Appointment appointment, AuditAction action, String oldValue) {
		Appointment saved = appointmentRepository.saveAndFlush(appointment);
		auditService.record(AppointmentService.AUDIT_ENTITY_TYPE, saved.getId(), action, oldValue,
				AuditValues.totals(saved.getTotal(), saved.getBalance()));
		return respond(saved);
	}

	/**
	 * The forced version increment is applied by Hibernate when the transaction commits, after the response is built, so
	 * the response carries the version the appointment has once this call has committed. The appointment row itself is
	 * not modified here, so that is exactly the loaded version plus one.
	 */
	private AppointmentResponse respond(Appointment appointment) {
		return AppointmentResponse.from(appointment).withVersion(appointment.getVersion() + 1);
	}

	private Appointment loadEditable(Long id, String what) {
		Appointment appointment = appointmentRepository.findByIdForVersionIncrement(id)
				.orElseThrow(() -> new NotFoundException("Appointment " + id + " not found"));
		if (currentUser.role() != Role.VET || !appointment.getVet().getId().equals(currentUser.id())) {
			throw new AccessDeniedException("Only the assigned veterinarian can change line items and prescriptions");
		}
		if (!stateMachine.isEditable(appointment.getStatus())) {
			throw new ConflictException(what + " cannot be changed while the appointment is " + appointment.getStatus());
		}
		return appointment;
	}

	/** The performer defaults to the acting veterinarian and must be an existing, active employee. */
	private Employee resolvePerformer(Long performerId) {
		Long id = performerId == null ? currentUser.id() : performerId;
		Employee performer;
		try {
			performer = employeeService.get(id);
		}
		catch (NotFoundException ex) {
			throw new BadRequestException("Performer " + id + " does not exist");
		}
		if (!performer.isActive()) {
			throw new BadRequestException("Performer " + id + " is not active");
		}
		return performer;
	}
}
