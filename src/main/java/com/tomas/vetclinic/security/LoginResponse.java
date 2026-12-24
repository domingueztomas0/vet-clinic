package com.tomas.vetclinic.security;

import java.time.Instant;

import com.tomas.vetclinic.employee.Role;

public record LoginResponse(String token, String tokenType, Instant expiresAt, Role role) {
}
