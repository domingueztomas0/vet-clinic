package com.tomas.vetclinic.security;

import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Throwaway controller used only by the tests to verify the authorization rules.
 */
@RestController
@RequestMapping("/test-security")
class SecurityProbeController {

	private final CurrentUser currentUser;

	SecurityProbeController(CurrentUser currentUser) {
		this.currentUser = currentUser;
	}

	@GetMapping("/admin-only")
	@PreAuthorize("hasRole('ADMIN')")
	String adminOnly() {
		return "admin";
	}

	@GetMapping("/authenticated")
	Map<String, Object> authenticated() {
		return Map.of("id", currentUser.id(), "username", currentUser.username(), "role", currentUser.role().name());
	}
}
