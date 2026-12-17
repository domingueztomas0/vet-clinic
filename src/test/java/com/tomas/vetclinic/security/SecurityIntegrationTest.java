package com.tomas.vetclinic.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.EmployeeRole;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class SecurityIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private EmployeeRepository employeeRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void loginReturns200WithTokenForValidCredentials() throws Exception {
		Employee vet = testUsers.createVet();

		login(vet.getUsername(), TestUsers.PASSWORD)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.token", notNullValue()))
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.expiresAt", notNullValue()))
				.andExpect(jsonPath("$.role").value("VET"));
	}

	@Test
	void tokenFromLoginGrantsAccessToProtectedEndpoint() throws Exception {
		Employee vet = testUsers.createVet();
		String body = login(vet.getUsername(), TestUsers.PASSWORD).andReturn().getResponse().getContentAsString();
		JsonNode json = objectMapper.readTree(body);

		mockMvc.perform(get("/test-security/authenticated")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + json.get("token").asString()))
				.andExpect(status().isOk())
				.andExpect(content().string(vet.getId() + ":" + vet.getUsername() + ":VET"));
	}

	@Test
	void loginReturns401ForWrongPassword() throws Exception {
		Employee vet = testUsers.createVet();

		assertErrorShape(login(vet.getUsername(), "wrong-password"), 401, "Unauthorized", "/api/auth/login")
				.andExpect(jsonPath("$.message").value("Invalid username or password"));
	}

	@Test
	void loginReturns401ForUnknownUsername() throws Exception {
		assertErrorShape(login("nobody-" + System.nanoTime(), TestUsers.PASSWORD), 401, "Unauthorized",
				"/api/auth/login");
	}

	@Test
	void loginReturns401ForInactiveEmployee() throws Exception {
		Employee inactive = testUsers.createEmployee(EmployeeRole.VET, false);

		assertErrorShape(login(inactive.getUsername(), TestUsers.PASSWORD), 401, "Unauthorized", "/api/auth/login")
				.andExpect(jsonPath("$.message").value("Invalid username or password"));
	}

	@Test
	void loginReturns400ForBlankUsername() throws Exception {
		assertErrorShape(login("  ", TestUsers.PASSWORD), 400, "Bad Request", "/api/auth/login")
				.andExpect(jsonPath("$.details", hasSize(1)))
				.andExpect(jsonPath("$.details[0].field").value("username"));
	}

	@Test
	void returns401WithJsonBodyWhenNoTokenIsSent() throws Exception {
		assertErrorShape(mockMvc.perform(get("/test-security/authenticated")), 401, "Unauthorized",
				"/test-security/authenticated")
				.andExpect(jsonPath("$.message").value("Authentication is required"));
	}

	@Test
	void returns401WithJsonBodyForUnknownPathWithoutToken() throws Exception {
		assertErrorShape(mockMvc.perform(get("/api/does-not-exist")), 401, "Unauthorized", "/api/does-not-exist");
	}

	@Test
	void returns403WithJsonBodyWhenVetCallsAdminOnlyEndpoint() throws Exception {
		assertErrorShape(mockMvc.perform(get("/test-security/admin-only")
				.header(HttpHeaders.AUTHORIZATION, testUsers.vetBearer())), 403, "Forbidden",
				"/test-security/admin-only")
				.andExpect(jsonPath("$.message").value("Access is denied"));
	}

	@Test
	void returns200WhenAdminCallsAdminOnlyEndpoint() throws Exception {
		mockMvc.perform(get("/test-security/admin-only")
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isOk())
				.andExpect(content().string("admin"));
	}

	@Test
	void returns200WhenVetCallsAuthenticatedOnlyEndpoint() throws Exception {
		mockMvc.perform(get("/test-security/authenticated")
				.header(HttpHeaders.AUTHORIZATION, testUsers.vetBearer()))
				.andExpect(status().isOk());
	}

	@Test
	void returns401ForExpiredToken() throws Exception {
		Employee admin = testUsers.createAdmin();

		assertErrorShape(mockMvc.perform(get("/test-security/authenticated")
				.header(HttpHeaders.AUTHORIZATION, testUsers.expiredBearer(admin))), 401, "Unauthorized",
				"/test-security/authenticated");
	}

	@Test
	void returns401ForTokenWithTamperedPayload() throws Exception {
		String vetToken = testUsers.vetBearer().substring("Bearer ".length());
		String adminToken = testUsers.adminBearer().substring("Bearer ".length());
		String[] vetParts = vetToken.split("\\.");
		String[] adminParts = adminToken.split("\\.");
		String forged = vetParts[0] + "." + adminParts[1] + "." + vetParts[2];

		assertErrorShape(mockMvc.perform(get("/test-security/admin-only")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + forged)), 401, "Unauthorized",
				"/test-security/admin-only");
	}

	@Test
	void returns401ForTokenSignedWithAnotherKey() throws Exception {
		Employee admin = testUsers.createAdmin();
		byte[] otherKey = "another-secret-another-secret-another-secret".getBytes(StandardCharsets.UTF_8);
		NimbusJwtEncoder foreignEncoder = new NimbusJwtEncoder(
				new ImmutableSecret<>(new SecretKeySpec(otherKey, "HmacSHA256")));
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.subject(admin.getUsername())
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plus(Duration.ofMinutes(5)))
				.claim(JwtService.CLAIM_EMPLOYEE_ID, admin.getId())
				.claim(JwtService.CLAIM_ROLE, "ADMIN")
				.build();
		String token = foreignEncoder.encode(JwtEncoderParameters.from(
				JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

		assertErrorShape(mockMvc.perform(get("/test-security/admin-only")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)), 401, "Unauthorized",
				"/test-security/admin-only");
	}

	@Test
	void returns401ForGarbageToken() throws Exception {
		assertErrorShape(mockMvc.perform(get("/test-security/authenticated")
				.header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt")), 401, "Unauthorized",
				"/test-security/authenticated");
	}

	@Test
	void healthEndpointIsReachableWithoutToken() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@Test
	void storesPasswordAsBcryptHashNotPlainText() {
		Employee vet = testUsers.createVet();

		String hash = employeeRepository.findByUsername(vet.getUsername()).orElseThrow().getPasswordHash();

		assertThat(hash)
				.isNotEqualTo(TestUsers.PASSWORD)
				.doesNotContain(TestUsers.PASSWORD)
				.startsWith("$2");
		assertThat(passwordEncoder.matches(TestUsers.PASSWORD, hash)).isTrue();
	}

	@Test
	void loginResponseNeverContainsPasswordHash() throws Exception {
		Employee vet = testUsers.createVet();

		login(vet.getUsername(), TestUsers.PASSWORD)
				.andExpect(content().string(not(containsString("passwordHash"))))
				.andExpect(content().string(not(containsString(vet.getPasswordHash()))));
	}

	private ResultActions login(String username, String password) throws Exception {
		String body = objectMapper.writeValueAsString(new LoginRequest(username, password));
		return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions assertErrorShape(ResultActions result, int status, String error, String path)
			throws Exception {
		return result
				.andExpect(status().is(status))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.timestamp", notNullValue()))
				.andExpect(jsonPath("$.status").value(status))
				.andExpect(jsonPath("$.error").value(error))
				.andExpect(jsonPath("$.message", notNullValue()))
				.andExpect(jsonPath("$.path").value(path))
				.andExpect(jsonPath("$.details", notNullValue()));
	}
}
