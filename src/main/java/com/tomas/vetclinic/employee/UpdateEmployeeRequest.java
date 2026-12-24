package com.tomas.vetclinic.employee;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Full update of an employee. A null password keeps the current one, and a null active flag keeps the current state.
 */
public record UpdateEmployeeRequest(
		@NotBlank(message = "must not be blank") @Size(max = 255, message = "must be at most 255 characters") String fullName,
		@NotBlank(message = "must not be blank") @Size(min = 3, max = 50, message = "must be between 3 and 50 characters") String username,
		@Size(min = 8, max = 72, message = "must be between 8 and 72 characters") String password,
		@NotNull(message = "is required") Role role,
		@Size(max = 255, message = "must be at most 255 characters") String specialization,
		Boolean active) {

	@AssertTrue(message = "specialization is allowed only for VET employees")
	public boolean isSpecializationAllowed() {
		return SpecializationRule.isAllowed(role, specialization);
	}
}
