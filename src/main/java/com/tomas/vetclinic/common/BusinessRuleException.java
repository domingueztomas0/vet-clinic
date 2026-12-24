package com.tomas.vetclinic.common;

public class BusinessRuleException extends ConflictException {

	public BusinessRuleException(String message) {
		super(message);
	}
}
