package com.tomas.vetclinic.appointment.statemachine;

import com.tomas.vetclinic.appointment.AppointmentStatus;
import com.tomas.vetclinic.common.BusinessRuleException;

/** A requested status change is not allowed. Answered with 409 by the shared error handler. */
public class InvalidTransitionException extends BusinessRuleException {

	public InvalidTransitionException(AppointmentStatus current, AppointmentStatus target, String rule) {
		super("Cannot move appointment from " + current + " to " + target + ": " + rule);
	}
}
