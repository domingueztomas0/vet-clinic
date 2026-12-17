package com.tomas.vetclinic.employee;

import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * A member of the clinic staff who can log in to the API.
 */
@Entity
@Table(name = "employees")
public class Employee extends BaseEntity {

	@Column(nullable = false)
	private String fullName;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private EmployeeRole role;

	private String specialization;

	@Column(nullable = false, unique = true, length = 50)
	private String username;

	@Column(nullable = false)
	private String passwordHash;

	@Column(nullable = false)
	private boolean active = true;

	protected Employee() {
	}

	public Employee(String fullName, EmployeeRole role, String specialization, String username,
			String passwordHash) {
		this.fullName = fullName;
		this.role = role;
		this.specialization = specialization;
		this.username = username;
		this.passwordHash = passwordHash;
	}

	public String getFullName() {
		return fullName;
	}

	public EmployeeRole getRole() {
		return role;
	}

	public String getSpecialization() {
		return specialization;
	}

	public String getUsername() {
		return username;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	public void updateProfile(String fullName, EmployeeRole role, String specialization, String username) {
		this.fullName = fullName;
		this.role = role;
		this.specialization = specialization;
		this.username = username;
	}

	public void changePasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}
}
