package com.tomas.vetclinic.employee;

import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmployeeService {

	private final EmployeeRepository employeeRepository;
	private final PasswordEncoder passwordEncoder;
	private final CurrentUser currentUser;

	public EmployeeService(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder,
			CurrentUser currentUser) {
		this.employeeRepository = employeeRepository;
		this.passwordEncoder = passwordEncoder;
		this.currentUser = currentUser;
	}

	@Transactional
	public EmployeeResponse create(CreateEmployeeRequest request) {
		if (employeeRepository.existsByUsername(request.username())) {
			throw usernameTaken(request.username());
		}
		Employee employee = new Employee(request.fullName(), request.role(),
				normalize(request.specialization()), request.username(),
				passwordEncoder.encode(request.password()));
		return EmployeeResponse.from(employeeRepository.saveAndFlush(employee));
	}

	@Transactional(readOnly = true)
	public EmployeeResponse get(Long id) {
		return EmployeeResponse.from(find(id));
	}

	@Transactional(readOnly = true)
	public Page<EmployeeResponse> list(EmployeeRole role, Boolean active, Pageable pageable) {
		return employeeRepository.search(role, active, pageable).map(EmployeeResponse::from);
	}

	@Transactional
	public EmployeeResponse update(Long id, EmployeeRequest request) {
		Employee employee = find(id);
		if (employeeRepository.existsByUsernameAndIdNot(request.username(), id)) {
			throw usernameTaken(request.username());
		}
		employee.updateProfile(request.fullName(), request.role(), normalize(request.specialization()),
				request.username());
		if (request.password() != null) {
			employee.changePasswordHash(passwordEncoder.encode(request.password()));
		}
		return EmployeeResponse.from(employeeRepository.saveAndFlush(employee));
	}

	@Transactional
	public void deactivate(Long id) {
		Employee employee = find(id);
		if (employee.getId().equals(currentUser.id())) {
			throw new ConflictException("You cannot deactivate your own account");
		}
		employee.setActive(false);
	}

	private Employee find(Long id) {
		return employeeRepository.findById(id)
				.orElseThrow(() -> new NotFoundException("Employee " + id + " not found"));
	}

	private ConflictException usernameTaken(String username) {
		return new ConflictException("Username '" + username + "' is already in use");
	}

	private String normalize(String specialization) {
		return specialization == null || specialization.isBlank() ? null : specialization.trim();
	}
}
