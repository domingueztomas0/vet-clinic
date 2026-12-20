package com.tomas.vetclinic.appointment;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.audit.AuditAction;
import com.tomas.vetclinic.audit.AuditService;
import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.MedicationRepository;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.catalog.ServiceItemRepository;
import com.tomas.vetclinic.common.BadRequestException;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adds and removes the line items and prescriptions of an appointment. Only the assigned vet may do it, and only
 * while the state machine says the appointment is editable. Every change of the total writes exactly one audit entry
 * in the same transaction.
 */
@Service
public class AppointmentItemService {

	private final AppointmentRepository appointmentRepository;
	private final ServiceItemRepository serviceItemRepository;
	private final MedicationRepository medicationRepository;
	private final EmployeeRepository employeeRepository;
	private final CurrentUser currentUser;
	private final AppointmentStateMachine stateMachine;
	private final AuditService auditService;

	public AppointmentItemService(AppointmentRepository appointmentRepository,
			ServiceItemRepository serviceItemRepository, MedicationRepository medicationRepository,
			EmployeeRepository employeeRepository, CurrentUser currentUser, AppointmentStateMachine stateMachine,
			AuditService auditService) {
		this.appointmentRepository = appointmentRepository;
		this.serviceItemRepository = serviceItemRepository;
		this.medicationRepository = medicationRepository;
		this.employeeRepository = employeeRepository;
		this.currentUser = currentUser;
		this.stateMachine = stateMachine;
		this.auditService = auditService;
	}

	@Transactional
	public AppointmentResponse addLineItem(Long appointmentId, LineItemRequest request) {
		Appointment appointment = loadEditable(appointmentId, "line items");
		Employee performer = resolvePerformer(request.performerId());
		String oldValue = describeAmounts(appointment);

		int quantity = request.quantity();
		if (request.serviceId() != null) {
			ServiceItem service = serviceItemRepository.findById(request.serviceId()).orElseThrow(
					() -> new NotFoundException("Service " + request.serviceId() + " not found"));
			appointment.addServiceLineItem(service, quantity, performer);
		}
		else {
			Medication medication = medicationRepository.findById(request.medicationId()).orElseThrow(
					() -> new NotFoundException("Medication " + request.medicationId() + " not found"));
			appointment.addMedicationLineItem(medication, quantity, performer);
		}
		appointmentRepository.flush();
		auditService.record(AppointmentService.AUDIT_ENTITY_TYPE, appointment.getId(), AuditAction.LINE_ITEM_ADDED,
				oldValue, describeAmounts(appointment));
		return AppointmentResponse.from(appointment);
	}

	@Transactional
	public AppointmentResponse removeLineItem(Long appointmentId, Long itemId) {
		Appointment appointment = loadForVet(appointmentId);
		LineItem item = appointment.findLineItem(itemId).orElseThrow(() -> new NotFoundException(
				"Line item " + itemId + " not found in appointment " + appointmentId));
		checkEditable(appointment, "line items");
		String oldValue = describeAmounts(appointment);

		appointment.removeLineItem(item);
		appointmentRepository.flush();
		auditService.record(AppointmentService.AUDIT_ENTITY_TYPE, appointment.getId(), AuditAction.LINE_ITEM_REMOVED,
				oldValue, describeAmounts(appointment));
		return AppointmentResponse.from(appointment);
	}

	/** Prescriptions do not change the total, so they write no audit entry. */
	@Transactional
	public AppointmentResponse addPrescription(Long appointmentId, PrescriptionRequest request) {
		Appointment appointment = loadEditable(appointmentId, "prescriptions");
		Medication medication = medicationRepository.findById(request.medicationId()).orElseThrow(
				() -> new NotFoundException("Medication " + request.medicationId() + " not found"));
		appointment.addPrescription(medication, request.dosage().trim(), request.frequency().trim(),
				request.courseDays());
		appointmentRepository.flush();
		return AppointmentResponse.from(appointment);
	}

	@Transactional
	public AppointmentResponse removePrescription(Long appointmentId, Long prescriptionId) {
		Appointment appointment = loadForVet(appointmentId);
		Prescription prescription = appointment.findPrescription(prescriptionId).orElseThrow(
				() -> new NotFoundException("Prescription " + prescriptionId + " not found in appointment "
						+ appointmentId));
		checkEditable(appointment, "prescriptions");

		appointment.removePrescription(prescription);
		appointmentRepository.flush();
		return AppointmentResponse.from(appointment);
	}

	private Appointment loadEditable(Long appointmentId, String what) {
		Appointment appointment = loadForVet(appointmentId);
		checkEditable(appointment, what);
		return appointment;
	}

	/** Loads the appointment for a change and requires that the acting employee is its assigned vet. */
	private Appointment loadForVet(Long appointmentId) {
		Appointment appointment = appointmentRepository.findForUpdateById(appointmentId)
				.orElseThrow(() -> new NotFoundException("Appointment " + appointmentId + " not found"));
		if (!appointment.getVet().getId().equals(currentUser.id())) {
			throw new AccessDeniedException("Only the assigned vet can change line items and prescriptions");
		}
		return appointment;
	}

	private void checkEditable(Appointment appointment, String what) {
		if (!stateMachine.isEditable(appointment.getStatus())) {
			throw new ConflictException(
					"The " + what + " cannot be changed while the appointment is " + appointment.getStatus());
		}
	}

	private Employee resolvePerformer(Long performerId) {
		Long id = performerId != null ? performerId : currentUser.id();
		Employee performer = employeeRepository.findById(id)
				.orElseThrow(() -> new NotFoundException("Employee " + id + " not found"));
		if (!performer.isActive()) {
			throw new BadRequestException("Employee " + id + " is not active and cannot be the performer");
		}
		return performer;
	}

	private static String describeAmounts(Appointment appointment) {
		return "total=" + appointment.getTotal().toPlainString() + "; balance="
				+ appointment.getBalance().toPlainString();
	}
}
