package com.tomas.vetclinic.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.tomas.vetclinic.employee.Employee;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Issues signed (HS256) access tokens for employees.
 */
@Service
public class JwtService {

	public static final String CLAIM_ROLE = "role";
	public static final String CLAIM_EMPLOYEE_ID = "employeeId";

	private final JwtEncoder jwtEncoder;
	private final JwtProperties properties;
	private final Clock clock;

	public JwtService(JwtEncoder jwtEncoder, JwtProperties properties, Clock clock) {
		this.jwtEncoder = jwtEncoder;
		this.properties = properties;
		this.clock = clock;
	}

	public IssuedToken issue(Employee employee) {
		Instant issuedAt = clock.instant();
		Instant expiresAt = issuedAt.plus(Duration.ofMinutes(properties.expirationMinutes()));
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.subject(employee.getUsername())
				.issuedAt(issuedAt)
				.expiresAt(expiresAt)
				.claim(CLAIM_EMPLOYEE_ID, employee.getId())
				.claim(CLAIM_ROLE, employee.getRole().name())
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		return new IssuedToken(token, expiresAt);
	}

	public record IssuedToken(String token, Instant expiresAt) {
	}
}
