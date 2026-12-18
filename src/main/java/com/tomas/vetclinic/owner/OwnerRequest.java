package com.tomas.vetclinic.owner;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record OwnerRequest(
		@NotBlank @Size(max = 255) String fullName,
		@NotBlank @Pattern(regexp = "^\\+?[0-9][0-9 ()-]{5,19}$", message = "must be a valid phone number")
		String phone,
		@Email @Size(max = 255) String email) {
}
