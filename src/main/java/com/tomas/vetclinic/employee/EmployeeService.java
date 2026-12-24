package com.tomas.vetclinic.employee;

import java.util.Set;

import com.tomas.vetclinic.common.BusinessRuleException;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.SortProperties;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmployeeService {

	static final String USERNAME_EXISTS = "Username already exists";

	private static final Set<String> SORTABLE = Set.of("id", "fullName", "username", "role", "specialization",
			"active", "createdAt");

	private final EmployeeRepository employeeRepository;
	private final PasswordEncoder passwordEncoder;

	public EmployeeService(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder) {
		this.employeeRepository = employeeRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public Employee create(CreateEmployeeRequest request) {
		if (employeeRepository.existsByUsername(request.username())) {
			throw new ConflictException(USERNAME_EXISTS);
		}
		Employee employee = new Employee(request.fullName(), request.role(),
				normalizeSpecialization(request.specialization()), request.username(),
				passwordEncoder.encode(request.password()), true);
		return employeeRepository.saveAndFlush(employee);
	}

	@Transactional(readOnly = true)
	public Employee get(Long id) {
		return employeeRepository.findById(id).orElseThrow(() -> notFound(id));
	}

	@Transactional(readOnly = true)
	public Page<Employee> list(Role role, Boolean active, Pageable pageable) {
		SortProperties.validate(pageable, SORTABLE);
		return employeeRepository.search(role, active, pageable);
	}

	@Transactional
	public Employee update(Long id, UpdateEmployeeRequest request, Long currentEmployeeId) {
		Employee employee = get(id);
		if (employeeRepository.existsByUsernameAndIdNot(request.username(), id)) {
			throw new ConflictException(USERNAME_EXISTS);
		}
		if (Boolean.FALSE.equals(request.active()) && employee.isActive()) {
			assertNotSelf(id, currentEmployeeId);
		}
		employee.setFullName(request.fullName());
		employee.setUsername(request.username());
		employee.setRole(request.role());
		employee.setSpecialization(normalizeSpecialization(request.specialization()));
		if (request.password() != null) {
			employee.setPasswordHash(passwordEncoder.encode(request.password()));
		}
		if (request.active() != null) {
			employee.setActive(request.active());
		}
		return employeeRepository.saveAndFlush(employee);
	}

	@Transactional
	public Employee deactivate(Long id, Long currentEmployeeId) {
		Employee employee = get(id);
		assertNotSelf(id, currentEmployeeId);
		employee.setActive(false);
		return employeeRepository.saveAndFlush(employee);
	}

	private void assertNotSelf(Long id, Long currentEmployeeId) {
		if (id.equals(currentEmployeeId)) {
			throw new BusinessRuleException("An administrator cannot deactivate their own account");
		}
	}

	private String normalizeSpecialization(String specialization) {
		return specialization == null || specialization.isBlank() ? null : specialization.trim();
	}

	private NotFoundException notFound(Long id) {
		return new NotFoundException("Employee " + id + " not found");
	}
}
