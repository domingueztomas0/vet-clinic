package com.tomas.vetclinic.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class ProdConfigurationValidatorTest {

	private static final Properties DEFAULTS = ProdConfigurationValidator.loadDefaults();
	private static final String DEFAULT_SECRET = DEFAULTS.getProperty("app.jwt.secret");
	private static final String DEFAULT_PASSWORD = DEFAULTS.getProperty("app.bootstrap.admin.password");
	private static final String STRONG_SECRET = "a-production-secret-with-at-least-32-bytes!";
	private static final String STRONG_PASSWORD = "a-strong-admin-password";

	@Configuration
	@EnableConfigurationProperties({ JwtProperties.class, BootstrapProperties.class })
	@Import(ProdConfigurationValidator.class)
	static class ValidatorConfig {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(ValidatorConfig.class);

	private static JwtProperties jwt(String secret) {
		return new JwtProperties(secret, 60);
	}

	private static BootstrapProperties bootstrap(String password) {
		return new BootstrapProperties("admin", password, "Default Administrator");
	}

	@Test
	void packagedDefaultsAreTheDevelopmentValues() {
		assertThat(DEFAULT_SECRET).isNotBlank();
		assertThat(DEFAULT_PASSWORD).isEqualTo("admin123");
	}

	@Test
	void failsNamingTheJwtSecretWhenItIsStillTheDefault() {
		assertThatThrownBy(() -> new ProdConfigurationValidator(jwt(DEFAULT_SECRET), bootstrap(STRONG_PASSWORD)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("app.jwt.secret");
	}

	@Test
	void failsNamingTheAdminPasswordWhenItIsStillTheDefault() {
		assertThatThrownBy(() -> new ProdConfigurationValidator(jwt(STRONG_SECRET), bootstrap(DEFAULT_PASSWORD)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("app.bootstrap.admin.password");
	}

	@Test
	void acceptsOverriddenSecretAndPassword() {
		assertThatCode(() -> new ProdConfigurationValidator(jwt(STRONG_SECRET), bootstrap(STRONG_PASSWORD)))
				.doesNotThrowAnyException();
	}

	@Test
	void contextFailsWithProdProfileAndDefaultSecret() {
		runner.withPropertyValues("spring.profiles.active=prod", "app.jwt.secret=" + DEFAULT_SECRET,
				"app.jwt.expiration-minutes=60", "app.bootstrap.admin.password=" + STRONG_PASSWORD)
				.run(context -> assertThat(context).hasFailed().getFailure().rootCause()
						.hasMessageContaining("app.jwt.secret"));
	}

	@Test
	void contextFailsWithProdProfileAndDefaultAdminPassword() {
		runner.withPropertyValues("spring.profiles.active=prod", "app.jwt.secret=" + STRONG_SECRET,
				"app.jwt.expiration-minutes=60", "app.bootstrap.admin.password=" + DEFAULT_PASSWORD)
				.run(context -> assertThat(context).hasFailed().getFailure().rootCause()
						.hasMessageContaining("app.bootstrap.admin.password"));
	}

	@Test
	void contextStartsWithProdProfileWhenBothAreOverridden() {
		runner.withPropertyValues("spring.profiles.active=prod", "app.jwt.secret=" + STRONG_SECRET,
				"app.jwt.expiration-minutes=60", "app.bootstrap.admin.password=" + STRONG_PASSWORD)
				.run(context -> assertThat(context).hasNotFailed().hasSingleBean(ProdConfigurationValidator.class));
	}

	@Test
	void contextAcceptsTheDefaultsWithoutTheProdProfile() {
		runner.withPropertyValues("app.jwt.secret=" + DEFAULT_SECRET, "app.jwt.expiration-minutes=60",
				"app.bootstrap.admin.password=" + DEFAULT_PASSWORD)
				.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ProdConfigurationValidator.class));
	}
}
