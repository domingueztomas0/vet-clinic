package com.tomas.vetclinic.appointment;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A request to move an appointment to another status. The state machine decides whether the move is a forward step,
 * a cancellation or a rollback.
 */
public record TransitionRequest(
		@NotNull AppointmentStatus targetStatus,
		@Size(max = 500) String reason) {
}
