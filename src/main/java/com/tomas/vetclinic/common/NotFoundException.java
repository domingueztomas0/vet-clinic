package com.tomas.vetclinic.common;

import org.springframework.http.HttpStatus;

/**
 * The requested resource does not exist (HTTP 404).
 */
public class NotFoundException extends ApiException {

	public NotFoundException(String message) {
		super(HttpStatus.NOT_FOUND, message);
	}
}
