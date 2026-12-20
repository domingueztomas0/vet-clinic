package com.tomas.vetclinic.appointment.statemachine;

import java.math.BigDecimal;

import com.tomas.vetclinic.employee.EmployeeRole;

/**
 * Everything the state machine needs to know about the actor and the appointment to decide a transition.
 *
 * @param actorRole the role of the employee requesting the change
 * @param actorEmployeeId the id of the employee requesting the change
 * @param assignedVetId the id of the vet assigned to the appointment
 * @param reason the reason given with the request (may be null)
 * @param diagnosis the current diagnosis of the appointment (may be null)
 * @param balance the current balance of the appointment
 * @param petActive false when the pet is soft-deleted
 * @param ownerActive false when the owner of the pet is soft-deleted
 */
public record TransitionContext(EmployeeRole actorRole, Long actorEmployeeId, Long assignedVetId, String reason,
		String diagnosis, BigDecimal balance, boolean petActive, boolean ownerActive) {
}
