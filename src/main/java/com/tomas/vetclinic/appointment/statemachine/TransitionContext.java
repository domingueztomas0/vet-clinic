package com.tomas.vetclinic.appointment.statemachine;

import java.math.BigDecimal;

import com.tomas.vetclinic.employee.Role;

/**
 * Everything the state machine needs to know to judge a transition. The caller builds it from the appointment and the
 * current user, so the state machine never reads a repository or the security context.
 *
 * @param actorRole role of the user who requests the transition
 * @param actorEmployeeId employee id of that user
 * @param assignedVetId employee id of the vet assigned to the appointment
 * @param reason free-text reason, required by some transitions
 * @param diagnosis current diagnosis text of the appointment
 * @param balance current balance of the appointment, compared with {@code compareTo}
 * @param petActive false when the pet is soft-deleted
 * @param ownerActive false when the owner of the pet is soft-deleted
 */
public record TransitionContext(Role actorRole, Long actorEmployeeId, Long assignedVetId, String reason,
		String diagnosis, BigDecimal balance, boolean petActive, boolean ownerActive) {
}
