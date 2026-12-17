package com.tomas.vetclinic.security;

import java.time.Instant;

import com.tomas.vetclinic.employee.EmployeeRole;

public record LoginResponse(String token, String tokenType, Instant expiresAt, EmployeeRole role) {
}
