package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AppointmentRequest(
		@NotNull Long petId,
		@NotNull Long vetId,
		@NotNull LocalDateTime dateTime,
		@NotBlank @Size(max = 2000) String complaint) {
}
