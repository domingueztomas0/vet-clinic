package com.tomas.vetclinic.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.bootstrap.admin")
public record BootstrapProperties(String username, String password, String fullName) {
}
