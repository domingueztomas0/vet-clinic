package com.tomas.vetclinic.common;

import java.time.Instant;
import java.util.List;

/**
 * The JSON body returned for every error.
 *
 * @param details field-level problems; empty when the error is not tied to specific fields
 */
public record ErrorResponse(
		Instant timestamp,
		int status,
		String error,
		String message,
		String path,
		List<FieldDetail> details) {

	public record FieldDetail(String field, String message) {
	}
}
