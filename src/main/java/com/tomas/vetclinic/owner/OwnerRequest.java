package com.tomas.vetclinic.owner;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body for creating and fully updating an owner. The email is optional.
 */
public record OwnerRequest(
		@NotBlank(message = "must not be blank") @Size(max = 255, message = "must be at most 255 characters") String fullName,
		@NotBlank(message = "must not be blank") @Pattern(regexp = "^\\+?[0-9][0-9 ()\\-]{5,19}$", message = "must be a valid phone number") String phone,
		@Email(message = "must be a valid email address") @Size(max = 255, message = "must be at most 255 characters") String email) {
}
