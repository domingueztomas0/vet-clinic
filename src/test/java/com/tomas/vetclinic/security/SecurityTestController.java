package com.tomas.vetclinic.security;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Throwaway controller used to verify the authentication and role rules.
 */
@RestController
@RequestMapping("/test-security")
class SecurityTestController {

	private final CurrentUser currentUser;

	SecurityTestController(CurrentUser currentUser) {
		this.currentUser = currentUser;
	}

	@GetMapping("/admin-only")
	@PreAuthorize("hasRole('ADMIN')")
	String adminOnly() {
		return "admin";
	}

	@GetMapping("/authenticated")
	String authenticated() {
		return currentUser.id() + ":" + currentUser.username() + ":" + currentUser.role();
	}
}
