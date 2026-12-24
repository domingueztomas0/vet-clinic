package com.tomas.vetclinic.security;

import com.tomas.vetclinic.common.UnauthorizedException;
import com.tomas.vetclinic.employee.Role;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Exposes the authenticated employee (id, username, role) taken from the JWT in the security context.
 */
@Component
public class CurrentUser {

	public Long id() {
		Number id = jwt().getClaim(JwtService.EMPLOYEE_ID_CLAIM);
		if (id == null) {
			throw new UnauthorizedException("Token does not identify an employee");
		}
		return id.longValue();
	}

	public String username() {
		return jwt().getSubject();
	}

	public Role role() {
		String role = jwt().getClaimAsString(JwtService.ROLE_CLAIM);
		try {
			return Role.valueOf(role);
		}
		catch (IllegalArgumentException | NullPointerException ex) {
			throw new UnauthorizedException("Token does not carry a valid role");
		}
	}

	public boolean isAdmin() {
		return role() == Role.ADMIN;
	}

	private Jwt jwt() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
			return jwt;
		}
		throw new UnauthorizedException("No authenticated employee");
	}
}
