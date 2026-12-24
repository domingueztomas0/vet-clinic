package com.tomas.vetclinic.security;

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

	public AuthService(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder,
			JwtService jwtService) {
		this.employeeRepository = employeeRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
	}

	@Transactional(readOnly = true)
	public LoginResponse login(LoginRequest request) {
		Employee employee = employeeRepository.findByUsername(request.username())
				.filter(Employee::isActive)
				.filter(candidate -> passwordEncoder.matches(request.password(), candidate.getPasswordHash()))
				.orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS));
		JwtService.IssuedToken issued = jwtService.issue(employee);
		return new LoginResponse(issued.token(), "Bearer", issued.expiresAt(), employee.getRole());
	}
}
