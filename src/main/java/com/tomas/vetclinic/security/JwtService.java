package com.tomas.vetclinic.security;

import java.time.Duration;
import java.time.Instant;

import com.tomas.vetclinic.employee.Employee;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

	static final String ROLE_CLAIM = "role";
	static final String EMPLOYEE_ID_CLAIM = "employeeId";

	private final JwtEncoder encoder;
	private final JwtProperties properties;

	public JwtService(JwtEncoder encoder, JwtProperties properties) {
		this.encoder = encoder;
		this.properties = properties;
	}

	public IssuedToken issue(Employee employee) {
		return issue(employee, Instant.now(), Duration.ofMinutes(properties.expirationMinutes()));
	}

	IssuedToken issue(Employee employee, Instant issuedAt, Duration validity) {
		Instant expiresAt = issuedAt.plus(validity);
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.subject(employee.getUsername())
				.issuedAt(issuedAt)
				.expiresAt(expiresAt)
				.claim(EMPLOYEE_ID_CLAIM, employee.getId())
				.claim(ROLE_CLAIM, employee.getRole().name())
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		return new IssuedToken(token, expiresAt);
	}

	public record IssuedToken(String token, Instant expiresAt) {
	}
}
