package com.tomas.vetclinic.employee;

import java.time.Instant;

/**
 * Employee representation exposed by the API. Built from an explicit field list so the password hash never leaks.
 */
public record EmployeeResponse(Long id, String fullName, String username, Role role, String specialization,
		boolean active, Instant createdAt) {

	public static EmployeeResponse from(Employee employee) {
		return new EmployeeResponse(employee.getId(), employee.getFullName(), employee.getUsername(),
				employee.getRole(), employee.getSpecialization(), employee.isActive(), employee.getCreatedAt());
	}
}
