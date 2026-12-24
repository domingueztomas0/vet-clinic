package com.tomas.vetclinic.security;

import java.io.IOException;
import java.util.Properties;

import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.stereotype.Component;

/**
 * Fails the application context when the {@code prod} profile is active and the JWT secret or the bootstrap admin
 * password still has the committed development default. The defaults are read from the packaged
 * {@code application.properties}, so they are defined in one place only.
 */
@Component
@Profile("prod")
public class ProdConfigurationValidator {

	static final String DEFAULTS_RESOURCE = "application.properties";
	static final String JWT_SECRET_KEY = "app.jwt.secret";
	static final String ADMIN_PASSWORD_KEY = "app.bootstrap.admin.password";

	public ProdConfigurationValidator(JwtProperties jwtProperties, BootstrapProperties bootstrapProperties) {
		Properties defaults = loadDefaults();
		validate(jwtProperties, bootstrapProperties, defaults.getProperty(JWT_SECRET_KEY),
				defaults.getProperty(ADMIN_PASSWORD_KEY));
	}

	static void validate(JwtProperties jwtProperties, BootstrapProperties bootstrapProperties,
			String defaultJwtSecret, String defaultAdminPassword) {
		if (defaultJwtSecret != null && defaultJwtSecret.equals(jwtProperties.secret())) {
			throw new IllegalStateException(JWT_SECRET_KEY
					+ " still has the committed development default; override it (APP_JWT_SECRET) when the prod profile is active");
		}
		if (defaultAdminPassword != null && defaultAdminPassword.equals(bootstrapProperties.password())) {
			throw new IllegalStateException(ADMIN_PASSWORD_KEY
					+ " still has the committed development default; override it (APP_BOOTSTRAP_ADMIN_PASSWORD) when the prod profile is active");
		}
	}

	static Properties loadDefaults() {
		try {
			return PropertiesLoaderUtils.loadProperties(new ClassPathResource(DEFAULTS_RESOURCE));
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot read the default configuration " + DEFAULTS_RESOURCE, ex);
		}
	}
}
