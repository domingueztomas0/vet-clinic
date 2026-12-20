package com.tomas.vetclinic.security;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * JWT settings.
 *
 * @param secret            HMAC key material; HS256 needs at least 32 characters
 * @param expirationMinutes lifetime of an issued token
 */
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
		@NotBlank @Size(min = 32, message = "app.jwt.secret must have at least 32 characters") String secret,
		@Min(1) long expirationMinutes) {
}
