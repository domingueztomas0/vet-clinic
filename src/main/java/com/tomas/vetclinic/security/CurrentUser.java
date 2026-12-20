package com.tomas.vetclinic.security;

import com.tomas.vetclinic.employee.EmployeeRole;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Exposes the authenticated employee (taken from the JWT claims) to services.
 */
@Component
public class CurrentUser {

	public Long id() {
		Number id = jwt().getClaim(JwtService.CLAIM_EMPLOYEE_ID);
		if (id == null) {
			throw new AuthenticationCredentialsNotFoundException("Token has no employee id");
		}
		return id.longValue();
	}

	public String username() {
		return jwt().getSubject();
	}

	public EmployeeRole role() {
		String role = jwt().getClaimAsString(JwtService.CLAIM_ROLE);
		if (role == null) {
			throw new AuthenticationCredentialsNotFoundException("Token has no role");
		}
		return EmployeeRole.valueOf(role);
	}

	private Jwt jwt() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
			throw new AuthenticationCredentialsNotFoundException("No authenticated employee");
		}
		return jwt;
	}
}
