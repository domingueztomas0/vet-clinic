package com.tomas.vetclinic.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.Role;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private EmployeeRepository employeeRepository;

	@Autowired
	private BootstrapProperties bootstrapProperties;

	private ResultActions login(String username, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
	}

	private void assertErrorShape(ResultActions result, int status, String error, String path) throws Exception {
		result.andExpect(jsonPath("$.timestamp").isString())
				.andExpect(jsonPath("$.status").value(status))
				.andExpect(jsonPath("$.error").value(error))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.path").value(path))
				.andExpect(jsonPath("$.details").isArray());
	}

	@Test
	void returns200WithTokenWhenCredentialsAreValid() throws Exception {
		Employee vet = testUsers.createVet();

		login(vet.getUsername(), TestUsers.PASSWORD)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.expiresAt").isString())
				.andExpect(jsonPath("$.role").value("VET"));
	}

	@Test
	void issuedTokenIsAcceptedOnProtectedEndpoint() throws Exception {
		Employee admin = testUsers.createAdmin();
		String body = login(admin.getUsername(), TestUsers.PASSWORD).andExpect(status().isOk()).andReturn()
				.getResponse().getContentAsString();
		String token = body.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");

		mockMvc.perform(get("/test-security/admin-only").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());
	}

	@Test
	void returns401WhenPasswordIsWrong() throws Exception {
		Employee vet = testUsers.createVet();

		ResultActions result = login(vet.getUsername(), "wrong-password");

		result.andExpect(status().isUnauthorized());
		assertErrorShape(result, 401, "Unauthorized", "/api/auth/login");
	}

	@Test
	void returns401WhenUserDoesNotExist() throws Exception {
		ResultActions result = login("nobody-here", "whatever");

		result.andExpect(status().isUnauthorized());
		assertErrorShape(result, 401, "Unauthorized", "/api/auth/login");
	}

	@Test
	void returns401WhenEmployeeIsInactive() throws Exception {
		Employee inactive = testUsers.create(Role.VET, false);

		ResultActions result = login(inactive.getUsername(), TestUsers.PASSWORD);

		result.andExpect(status().isUnauthorized());
		assertErrorShape(result, 401, "Unauthorized", "/api/auth/login");
	}

	@Test
	void returns400WhenLoginBodyIsMissingFields() throws Exception {
		ResultActions result = mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"\"}"));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/api/auth/login");
	}

	@Test
	void returns401WithJsonErrorBodyWhenNoTokenIsSent() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-security/authenticated"));

		result.andExpect(status().isUnauthorized());
		assertErrorShape(result, 401, "Unauthorized", "/test-security/authenticated");
	}

	@Test
	void returns403WithJsonErrorBodyWhenVetCallsAdminOnlyEndpoint() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-security/admin-only")
				.header(HttpHeaders.AUTHORIZATION, testUsers.vetBearer()));

		result.andExpect(status().isForbidden());
		assertErrorShape(result, 403, "Forbidden", "/test-security/admin-only");
	}

	@Test
	void returns200WhenAdminCallsAdminOnlyEndpoint() throws Exception {
		mockMvc.perform(get("/test-security/admin-only")
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isOk());
	}

	@Test
	void returns200WhenVetCallsAuthenticatedEndpointAndExposesCurrentUser() throws Exception {
		Employee vet = testUsers.createVet();

		mockMvc.perform(get("/test-security/authenticated")
				.header(HttpHeaders.AUTHORIZATION, testUsers.bearer(vet)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(vet.getId()))
				.andExpect(jsonPath("$.username").value(vet.getUsername()))
				.andExpect(jsonPath("$.role").value("VET"));
	}

	@Test
	void returns401WhenTokenIsExpired() throws Exception {
		Employee admin = testUsers.createAdmin();

		ResultActions result = mockMvc.perform(get("/test-security/authenticated")
				.header(HttpHeaders.AUTHORIZATION, testUsers.expiredBearer(admin)));

		result.andExpect(status().isUnauthorized());
		assertErrorShape(result, 401, "Unauthorized", "/test-security/authenticated");
	}

	@Test
	void returns401WhenTokenIsTampered() throws Exception {
		String token = testUsers.vetBearer();
		int signatureStart = token.lastIndexOf('.') + 1;
		char first = token.charAt(signatureStart);
		String tampered = token.substring(0, signatureStart) + (first == 'A' ? 'B' : 'A')
				+ token.substring(signatureStart + 1);

		ResultActions result = mockMvc.perform(get("/test-security/authenticated")
				.header(HttpHeaders.AUTHORIZATION, tampered));

		result.andExpect(status().isUnauthorized());
		assertErrorShape(result, 401, "Unauthorized", "/test-security/authenticated");
	}

	@Test
	void returns401WhenRoleInPayloadIsChangedWithoutResigning() throws Exception {
		String token = testUsers.vetBearer().substring("Bearer ".length());
		String[] parts = token.split("\\.");
		String payload = new String(java.util.Base64.getUrlDecoder().decode(parts[1]),
				java.nio.charset.StandardCharsets.UTF_8).replace("\"VET\"", "\"ADMIN\"");
		String forgedPayload = java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		String forged = parts[0] + "." + forgedPayload + "." + parts[2];

		mockMvc.perform(get("/test-security/admin-only").header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void returns401WhenAuthorizationHeaderIsNotABearerToken() throws Exception {
		mockMvc.perform(get("/test-security/authenticated").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void keepsHealthEndpointPublic() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@Test
	void returnsIdentical401BodiesForUnknownUserInactiveEmployeeAndWrongPassword() throws Exception {
		Employee active = testUsers.createVet();
		Employee inactive = testUsers.create(Role.VET, false);

		String unknown = login("nobody-" + java.util.UUID.randomUUID(), TestUsers.PASSWORD)
				.andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
		String inactiveBody = login(inactive.getUsername(), TestUsers.PASSWORD)
				.andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
		String wrongPassword = login(active.getUsername(), "wrong-password")
				.andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();

		assertThat(withoutTimestamp(inactiveBody)).isEqualTo(withoutTimestamp(unknown));
		assertThat(withoutTimestamp(wrongPassword)).isEqualTo(withoutTimestamp(unknown));
		assertThat(unknown).contains("Invalid username or password");
	}

	private static String withoutTimestamp(String body) {
		return body.replaceAll("\"timestamp\":\"[^\"]*\",?", "");
	}

	@Test
	void storesPasswordsAsBcryptHashes() {
		Employee vet = testUsers.createVet();

		Employee stored = employeeRepository.findByUsername(vet.getUsername()).orElseThrow();

		assertThat(stored.getPasswordHash()).isNotEqualTo(TestUsers.PASSWORD).startsWith("$2");
	}

	@Test
	void seedsDefaultAdminWhoCanLogIn() throws Exception {
		login(bootstrapProperties.username(), bootstrapProperties.password())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("ADMIN"));
		Employee seeded = employeeRepository.findByUsername(bootstrapProperties.username()).orElseThrow();
		assertThat(seeded.getPasswordHash()).isNotEqualTo(bootstrapProperties.password()).startsWith("$2");
	}
}
