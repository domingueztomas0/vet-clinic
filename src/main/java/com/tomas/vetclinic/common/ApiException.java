package com.tomas.vetclinic.common;

import org.springframework.http.HttpStatus;

/**
 * Base class of the application exceptions that map directly to an HTTP status.
 */
public abstract class ApiException extends RuntimeException {

	private final HttpStatus status;

	protected ApiException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
