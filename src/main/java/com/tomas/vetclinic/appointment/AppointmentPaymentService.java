package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.audit.AuditAction;
import com.tomas.vetclinic.audit.AuditService;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.employee.EmployeeRole;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers and lists the payments of an appointment. A payment is accepted only when the state machine says the
 * appointment can accept payments, and never for more than the current balance. The payment and its audit entry are
 * written in one transaction.
 */
@Service
public class AppointmentPaymentService {

	private final AppointmentRepository appointmentRepository;
	private final CurrentUser currentUser;
	private final AppointmentStateMachine stateMachine;
	private final AuditService auditService;
	private final Clock clock;

	public AppointmentPaymentService(AppointmentRepository appointmentRepository, CurrentUser currentUser,
			AppointmentStateMachine stateMachine, AuditService auditService, Clock clock) {
		this.appointmentRepository = appointmentRepository;
		this.currentUser = currentUser;
		this.stateMachine = stateMachine;
		this.auditService = auditService;
		this.clock = clock;
	}

	/**
	 * Registers a payment. The appointment is loaded with a forced version increment, so two concurrent payments
	 * conflict (the second one fails with an optimistic lock error, answered with 409) and cannot together exceed the
	 * balance.
	 */
	@Transactional
	public AppointmentResponse register(Long appointmentId, PaymentRequest request) {
		Appointment appointment = appointmentRepository.findForUpdateById(appointmentId)
				.orElseThrow(() -> new NotFoundException("Appointment " + appointmentId + " not found"));
		if (!stateMachine.canAcceptPayments(appointment.getStatus())) {
			throw new ConflictException(
					"Payments cannot be registered while the appointment is " + appointment.getStatus());
		}
		BigDecimal amount = request.amount().setScale(2);
		BigDecimal balance = appointment.getBalance();
		if (amount.compareTo(balance) > 0) {
			throw new ConflictException(
					"The payment of " + amount.toPlainString() + " exceeds the balance of " + balance.toPlainString());
		}
		String oldValue = AmountsAudit.describe(appointment);

		appointment.addPayment(amount, LocalDate.now(clock));
		appointmentRepository.flush();
		auditService.record(AppointmentService.AUDIT_ENTITY_TYPE, appointment.getId(),
				AuditAction.PAYMENT_REGISTERED, oldValue, AmountsAudit.describe(appointment));
		return AppointmentResponse.from(appointment);
	}

	/** The payments of an appointment, oldest first. Readable by an ADMIN or by the assigned vet. */
	@Transactional(readOnly = true)
	public List<PaymentResponse> list(Long appointmentId) {
		Appointment appointment = appointmentRepository.findById(appointmentId)
				.orElseThrow(() -> new NotFoundException("Appointment " + appointmentId + " not found"));
		if (currentUser.role() == EmployeeRole.VET && !appointment.getVet().getId().equals(currentUser.id())) {
			throw new AccessDeniedException("Appointment belongs to another vet");
		}
		return appointment.getPayments().stream().map(PaymentResponse::from).toList();
	}
}
