package com.tomas.vetclinic.common;

import org.springframework.http.HttpStatus;

/**
 * The request conflicts with the current state of the resource (HTTP 409).
 */
public class ConflictException extends ApiException {

	public ConflictException(String message) {
		super(HttpStatus.CONFLICT, message);
	}
}
