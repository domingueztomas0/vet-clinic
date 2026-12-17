package com.tomas.vetclinic.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.EmployeeRole;
import com.tomas.vetclinic.security.JwtService;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/**
 * Test helper that creates employees with unique usernames and returns bearer tokens for them.
 */
@Component
public class TestUsers {

	public static final String PASSWORD = "Passw0rd!123";

	private final EmployeeRepository employeeRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final JwtEncoder jwtEncoder;
	private final Clock clock;

	public TestUsers(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder,
			JwtService jwtService, JwtEncoder jwtEncoder, Clock clock) {
		this.employeeRepository = employeeRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.jwtEncoder = jwtEncoder;
		this.clock = clock;
	}

	public Employee createAdmin() {
		return createEmployee(EmployeeRole.ADMIN, true);
	}

	public Employee createVet() {
		return createEmployee(EmployeeRole.VET, true);
	}

	public Employee createEmployee(EmployeeRole role, boolean active) {
		String username = role.name().toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8);
		String specialization = role == EmployeeRole.VET ? "General practice" : null;
		Employee employee = new Employee("Test " + role, role, specialization, username,
				passwordEncoder.encode(PASSWORD));
		employee.setActive(active);
		return employeeRepository.save(employee);
	}

	/** The value of the {@code Authorization} header for a valid token of the employee. */
	public String bearer(Employee employee) {
		return "Bearer " + jwtService.issue(employee).token();
	}

	/** The {@code Authorization} header for a newly created ADMIN. */
	public String adminBearer() {
		return bearer(createAdmin());
	}

	/** The {@code Authorization} header for a newly created VET. */
	public String vetBearer() {
		return bearer(createVet());
	}

	/** A correctly signed token that expired one hour ago. */
	public String expiredBearer(Employee employee) {
		Instant now = clock.instant();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.subject(employee.getUsername())
				.issuedAt(now.minus(Duration.ofHours(2)))
				.expiresAt(now.minus(Duration.ofHours(1)))
				.claim(JwtService.CLAIM_EMPLOYEE_ID, employee.getId())
				.claim(JwtService.CLAIM_ROLE, employee.getRole().name())
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}
}
