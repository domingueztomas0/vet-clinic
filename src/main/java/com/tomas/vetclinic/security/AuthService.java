package com.tomas.vetclinic.security;

import java.util.UUID;

import com.tomas.vetclinic.common.UnauthorizedException;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	private static final String INVALID_CREDENTIALS = "Invalid username or password";

	private final EmployeeRepository employeeRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final String dummyHash;

	public AuthService(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder,
			JwtService jwtService) {
		this.employeeRepository = employeeRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	/**
	 * Runs exactly one password check per attempt. An unknown or inactive user is checked against a dummy hash made
	 * with the same encoder, so the response time does not reveal whether the username exists.
	 */
	@Transactional(readOnly = true)
	public LoginResponse login(LoginRequest request) {
		Employee employee = employeeRepository.findByUsername(request.username())
				.filter(Employee::isActive)
				.orElse(null);
		String hash = employee == null ? dummyHash : employee.getPasswordHash();
		boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
		if (employee == null || !passwordMatches) {
			throw new UnauthorizedException(INVALID_CREDENTIALS);
		}
		JwtService.IssuedToken issued = jwtService.issue(employee);
		return new LoginResponse(issued.token(), "Bearer", issued.expiresAt(), employee.getRole());
	}
}
