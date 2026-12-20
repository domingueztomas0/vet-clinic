package com.tomas.vetclinic.employee;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for updating an employee. The password is optional and is re-hashed only when given.
 */
public record EmployeeRequest(
		@NotBlank String fullName,
		@NotBlank @Size(min = 3, max = 50) String username,
		@Size(min = 8, max = 72) String password,
		@NotNull EmployeeRole role,
		@Size(max = 255) String specialization) {

	@AssertTrue(message = "specialization is allowed only for VET employees")
	public boolean isSpecializationAllowedForRole() {
		return specialization == null || specialization.isBlank() || role == EmployeeRole.VET;
	}
}
