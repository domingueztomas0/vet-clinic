package com.tomas.vetclinic.employee;

import java.time.Instant;

/**
 * Employee representation returned by the API. It never contains credentials.
 */
public record EmployeeResponse(
		Long id,
		String fullName,
		String username,
		EmployeeRole role,
		String specialization,
		boolean active,
		Instant createdAt) {

	public static EmployeeResponse from(Employee employee) {
		return new EmployeeResponse(employee.getId(), employee.getFullName(), employee.getUsername(),
				employee.getRole(), employee.getSpecialization(), employee.isActive(), employee.getCreatedAt());
	}
}
