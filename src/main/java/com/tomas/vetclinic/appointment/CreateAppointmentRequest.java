package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateAppointmentRequest(
		@NotNull(message = "must not be null") Long petId,
		@NotNull(message = "must not be null") Long vetId,
		@NotNull(message = "must not be null") LocalDateTime dateTime,
		@NotBlank(message = "must not be blank") @Size(max = Appointment.TEXT_LENGTH, message = "must be at most 4000 characters") String complaint) {
}
