package com.tomas.vetclinic.common;

import org.springframework.http.HttpStatus;

/**
 * Malformed or incomplete request that cannot be expressed with Bean Validation (HTTP 400).
 */
public class BadRequestException extends ApiException {

	public BadRequestException(String message) {
		super(HttpStatus.BAD_REQUEST, message);
	}
}
