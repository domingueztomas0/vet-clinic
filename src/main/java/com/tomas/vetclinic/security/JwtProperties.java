package com.tomas.vetclinic.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, long expirationMinutes) {

	public JwtProperties {
		if (secret == null || secret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
			throw new IllegalArgumentException("app.jwt.secret must be at least 32 bytes long for HS256");
		}
		if (expirationMinutes <= 0) {
			throw new IllegalArgumentException("app.jwt.expiration-minutes must be positive");
		}
	}
}
