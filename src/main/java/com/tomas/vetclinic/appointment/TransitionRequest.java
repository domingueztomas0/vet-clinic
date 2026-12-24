package com.tomas.vetclinic.appointment;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request to move an appointment to another status. Whether that is a forward move, a cancellation or a rollback is
 * decided by the state machine, not by the caller. The reason is capped so that it always fits the audit value column.
 */
public record TransitionRequest(
		@NotNull(message = "must not be null") AppointmentStatus targetStatus,
		@Size(max = TransitionRequest.MAX_REASON_LENGTH, message = "must be at most 1000 characters") String reason) {

	static final int MAX_REASON_LENGTH = 1000;
}
