package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.audit.AuditAction;
import com.tomas.vetclinic.audit.AuditService;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers payments against the balance of an appointment (ADMIN only, enforced on the endpoint). Checks run in this
 * order: Bean Validation 400 (amount above zero, at most two decimals, before the service is called), 404 (no such
 * appointment), 409 (the state machine says the appointment does not accept payments), 409 (the amount exceeds the
 * current balance; when the balance is zero or negative every payment is rejected). The service never names a status:
 * only the state machine decides which statuses accept payments.
 *
 * <p>
 * The appointment is loaded with a forced version increment, because adding a payment row does not change the
 * appointment row. A concurrent payment, line item change or transition on the same appointment therefore fails with an
 * optimistic-lock error (409) instead of letting two payments together exceed the balance. The payment and its audit
 * entry are written in one transaction, the entry after the payment has been flushed.
 *
 * <p>
 * The payment date is the day of registration on the application clock, which is UTC.
 */
@Service
public class AppointmentPaymentService {

	private final AppointmentRepository appointmentRepository;

	private final AppointmentStateMachine stateMachine;

	private final AuditService auditService;

	private final Clock clock;

	public AppointmentPaymentService(AppointmentRepository appointmentRepository, AppointmentStateMachine stateMachine,
			AuditService auditService, Clock clock) {
		this.appointmentRepository = appointmentRepository;
		this.stateMachine = stateMachine;
		this.auditService = auditService;
		this.clock = clock;
	}

	@Transactional
	public AppointmentResponse register(Long appointmentId, PaymentRequest request) {
		Appointment appointment = appointmentRepository.findByIdForVersionIncrement(appointmentId)
				.orElseThrow(() -> new NotFoundException("Appointment " + appointmentId + " not found"));
		if (!stateMachine.canAcceptPayments(appointment.getStatus())) {
			throw new ConflictException(
					"Payments cannot be registered while the appointment is " + appointment.getStatus());
		}
		BigDecimal amount = request.amount().setScale(2);
		BigDecimal balanceBefore = appointment.getBalance();
		if (amount.compareTo(balanceBefore) > 0) {
			throw new ConflictException("Payment of " + amount.toPlainString() + " exceeds the outstanding balance "
					+ balanceBefore.toPlainString());
		}

		appointment.addPayment(amount, LocalDate.now(clock));
		Appointment saved = appointmentRepository.saveAndFlush(appointment);
		auditService.record(AppointmentService.AUDIT_ENTITY_TYPE, saved.getId(), AuditAction.PAYMENT_REGISTERED,
				AuditValues.totals(saved.getTotal(), balanceBefore),
				AuditValues.totals(saved.getTotal(), saved.getBalance()));
		return AppointmentResponse.afterForcedIncrement(saved);
	}
}
