package com.tomas.vetclinic.common;

/**
 * A business rule was violated (HTTP 409).
 */
public class BusinessRuleException extends ConflictException {

	public BusinessRuleException(String message) {
		super(message);
	}
}
