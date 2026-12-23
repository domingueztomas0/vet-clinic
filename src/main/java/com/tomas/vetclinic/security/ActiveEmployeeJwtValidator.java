package com.tomas.vetclinic.security;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Rejects a token whose employee no longer exists or has been deactivated, so deactivation takes effect on the next
 * request instead of when the token expires.
 */
@Component
public class ActiveEmployeeJwtValidator implements OAuth2TokenValidator<Jwt> {

	private static final OAuth2Error INACTIVE = new OAuth2Error("invalid_token",
			"The employee of this token is not active", null);

	private final EmployeeRepository employeeRepository;

	public ActiveEmployeeJwtValidator(EmployeeRepository employeeRepository) {
		this.employeeRepository = employeeRepository;
	}

	@Override
	public OAuth2TokenValidatorResult validate(Jwt jwt) {
		Number employeeId = jwt.getClaim(JwtService.CLAIM_EMPLOYEE_ID);
		boolean active = employeeId != null && employeeRepository.findById(employeeId.longValue())
				.filter(Employee::isActive)
				.isPresent();
		return active ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(INACTIVE);
	}
}
