package com.tomas.vetclinic.appointment;

import com.tomas.vetclinic.employee.EmployeeRole;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * The per-appointment access rule for vets: a vet can read and change only the appointments assigned to them
 * (Assumption 9). An ADMIN is not restricted by the read rule.
 */
@Component
class AppointmentAccess {

	private final CurrentUser currentUser;

	AppointmentAccess(CurrentUser currentUser) {
		this.currentUser = currentUser;
	}

	/** Rejects with 403 when the current user is a vet and the appointment is assigned to another vet. */
	void requireReadable(Appointment appointment) {
		if (currentUser.role() == EmployeeRole.VET && !isAssignedToCurrentUser(appointment)) {
			throw new AccessDeniedException("Appointment belongs to another vet");
		}
	}

	/** Rejects with 403 unless the current user is the vet assigned to the appointment. */
	void requireAssignedVet(Appointment appointment, String deniedMessage) {
		if (!isAssignedToCurrentUser(appointment)) {
			throw new AccessDeniedException(deniedMessage);
		}
	}

	private boolean isAssignedToCurrentUser(Appointment appointment) {
		return appointment.getVet().getId().equals(currentUser.id());
	}
}
