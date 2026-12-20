package com.tomas.vetclinic.security;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	private static final String BEARER = "Bearer";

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
				.orElseThrow(() -> new BadCredentialsException("Invalid username or password"));
		JwtService.IssuedToken issued = jwtService.issue(employee);
		return new LoginResponse(issued.token(), BEARER, issued.expiresAt(), employee.getRole());
	}
}
