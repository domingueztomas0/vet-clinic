package com.tomas.vetclinic.security;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.Role;

import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Test helper that creates employees with unique usernames and issues bearer tokens for them.
 */
@Component
public class TestUsers {

	public static final String PASSWORD = "Passw0rd!";

	private final EmployeeRepository employeeRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;

	public TestUsers(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder,
			JwtService jwtService) {
		this.employeeRepository = employeeRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
	}

	public Employee createAdmin() {
		return create(Role.ADMIN, true);
	}

	public Employee createVet() {
		return create(Role.VET, true);
	}

	public Employee create(Role role, boolean active) {
		String username = role.name().toLowerCase() + "-" + UUID.randomUUID();
		String specialization = role == Role.VET ? "General practice" : null;
		Employee employee = new Employee("Test " + role, role, specialization, username,
				passwordEncoder.encode(PASSWORD), active);
		return employeeRepository.save(employee);
	}

	public String bearer(Employee employee) {
		return "Bearer " + jwtService.issue(employee).token();
	}

	public String adminBearer() {
		return bearer(createAdmin());
	}

	public String vetBearer() {
		return bearer(createVet());
	}

	public String expiredBearer(Employee employee) {
		Instant issuedAt = Instant.now().minus(Duration.ofHours(2));
		return "Bearer " + jwtService.issue(employee, issuedAt, Duration.ofHours(1)).token();
	}

	/**
	 * Runs the block with the security context holding a JWT principal for the employee, carrying the same claims as
	 * the tokens issued by {@link JwtService}. The previous security context is restored afterwards.
	 */
	public <T> T runAs(Employee employee, Supplier<T> block) {
		Instant issuedAt = Instant.now();
		Jwt jwt = Jwt.withTokenValue("test-token")
				.header("alg", "HS256")
				.subject(employee.getUsername())
				.issuedAt(issuedAt)
				.expiresAt(issuedAt.plus(Duration.ofHours(1)))
				.claim(JwtService.EMPLOYEE_ID_CLAIM, employee.getId())
				.claim(JwtService.ROLE_CLAIM, employee.getRole().name())
				.build();
		SecurityContext previous = SecurityContextHolder.getContext();
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(new JwtAuthenticationToken(jwt));
		SecurityContextHolder.setContext(context);
		try {
			return block.get();
		}
		finally {
			SecurityContextHolder.setContext(previous);
		}
	}
}
