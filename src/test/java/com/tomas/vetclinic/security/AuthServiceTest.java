package com.tomas.vetclinic.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import com.tomas.vetclinic.common.UnauthorizedException;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.Role;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

	private static final String PASSWORD = "Passw0rd!";

	private EmployeeRepository employeeRepository;
	private PasswordEncoder passwordEncoder;
	private JwtService jwtService;
	private AuthService authService;

	@BeforeEach
	void setUp() {
		employeeRepository = mock(EmployeeRepository.class);
		passwordEncoder = spy(new BCryptPasswordEncoder(4));
		jwtService = mock(JwtService.class);
		authService = new AuthService(employeeRepository, passwordEncoder, jwtService);
		clearInvocations(passwordEncoder);
	}

	private Employee employee(boolean active) {
		return new Employee("Test", Role.VET, null, "someone", passwordEncoder.encode(PASSWORD), active);
	}

	private void assertUniformFailure(LoginRequest request) {
		assertThatThrownBy(() -> authService.login(request))
				.isInstanceOf(UnauthorizedException.class)
				.hasMessage("Invalid username or password");
	}

	@Test
	void checksThePasswordExactlyOnceWhenTheUsernameIsUnknown() {
		when(employeeRepository.findByUsername("ghost")).thenReturn(Optional.empty());
		clearInvocations(passwordEncoder);

		assertUniformFailure(new LoginRequest("ghost", PASSWORD));

		verify(passwordEncoder, times(1)).matches(anyString(), anyString());
	}

	@Test
	void checksThePasswordExactlyOnceWhenTheEmployeeIsInactive() {
		Employee inactive = employee(false);
		when(employeeRepository.findByUsername("someone")).thenReturn(Optional.of(inactive));
		clearInvocations(passwordEncoder);

		assertUniformFailure(new LoginRequest("someone", PASSWORD));

		verify(passwordEncoder, times(1)).matches(anyString(), anyString());
	}

	@Test
	void checksThePasswordExactlyOnceWhenThePasswordIsWrong() {
		Employee active = employee(true);
		when(employeeRepository.findByUsername("someone")).thenReturn(Optional.of(active));
		clearInvocations(passwordEncoder);

		assertUniformFailure(new LoginRequest("someone", "wrong-password"));

		verify(passwordEncoder, times(1)).matches(anyString(), anyString());
	}

	@Test
	void checksThePasswordExactlyOnceAndIssuesATokenWhenCredentialsAreValid() {
		Employee employee = employee(true);
		Instant expiresAt = Instant.now().plusSeconds(3600);
		when(employeeRepository.findByUsername("someone")).thenReturn(Optional.of(employee));
		when(jwtService.issue(any(Employee.class))).thenReturn(new JwtService.IssuedToken("token-value", expiresAt));
		clearInvocations(passwordEncoder);

		LoginResponse response = authService.login(new LoginRequest("someone", PASSWORD));

		verify(passwordEncoder, times(1)).matches(anyString(), anyString());
		assertThat(response.token()).isEqualTo("token-value");
		assertThat(response.tokenType()).isEqualTo("Bearer");
		assertThat(response.role()).isEqualTo(Role.VET);
		assertThat(response.expiresAt()).isEqualTo(expiresAt);
	}

	@Test
	void usesTheSameEncoderForTheDummyHashSoTheCostFactorMatches() {
		AuthService created = new AuthService(employeeRepository, passwordEncoder, jwtService);

		assertThat(created).isNotNull();
		verify(passwordEncoder, times(1)).encode(anyString());
	}
}
