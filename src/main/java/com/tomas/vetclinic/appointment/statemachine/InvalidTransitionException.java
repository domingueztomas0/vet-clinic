package com.tomas.vetclinic.appointment.statemachine;

import com.tomas.vetclinic.common.BusinessRuleException;

/**
 * A requested status change is not allowed (HTTP 409).
 */
public class InvalidTransitionException extends BusinessRuleException {

	public InvalidTransitionException(String message) {
		super(message);
	}
}
