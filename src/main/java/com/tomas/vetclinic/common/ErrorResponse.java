package com.tomas.vetclinic.common;

import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;

public record ErrorResponse(
		Instant timestamp,
		int status,
		String error,
		String message,
		String path,
		List<ErrorDetail> details) {

	public static ErrorResponse of(HttpStatus status, String message, String path, List<ErrorDetail> details) {
		return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message, path,
				details == null ? List.of() : List.copyOf(details));
	}

	public static ErrorResponse of(HttpStatus status, String message, String path) {
		return of(status, message, path, List.of());
	}
}
