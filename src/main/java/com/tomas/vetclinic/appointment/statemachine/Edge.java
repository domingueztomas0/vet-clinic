package com.tomas.vetclinic.appointment.statemachine;

import java.util.Set;

import com.tomas.vetclinic.appointment.AppointmentStatus;
import com.tomas.vetclinic.employee.Role;

/**
 * One allowed move of the lifecycle, declared as data.
 *
 * <p>
 * An edge whose role is {@link Role#VET} is only open to the vet assigned to the appointment.
 *
 * @param from status the appointment must be in
 * @param to status the appointment moves to
 * @param kind classification of the move
 * @param role the only role allowed to perform it
 * @param guards conditions on the context, all of which must hold
 */
public record Edge(AppointmentStatus from, AppointmentStatus to, TransitionKind kind, Role role, Set<Guard> guards) {

	public Edge {
		guards = Set.copyOf(guards);
	}

	/** True when only the assigned vet (not any vet) may use this edge. */
	public boolean requiresAssignedVet() {
		return role == Role.VET;
	}
}
