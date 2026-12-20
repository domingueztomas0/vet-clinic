package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.tomas.vetclinic.support.ApiClient;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import tools.jackson.databind.ObjectMapper;

/**
 * Checks of what the application must never expose: the H2 console, extra actuator endpoints, stack traces and
 * anything beyond the shared error format.
 */
@IntegrationTest
class HardeningIntegrationTest {

	private static final Set<String> ERROR_FIELDS = Set.of("timestamp", "status", "error", "message", "path", "details");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private Environment environment;

	private ApiClient api;
	private String adminBearer;

	@BeforeEach
	void logIn() throws Exception {
		api = new ApiClient(mockMvc, objectMapper);
		adminBearer = api.login(testUsers.createAdmin().getUsername(), TestUsers.PASSWORD);
	}

	@Test
	void theH2ConsoleIsDisabledAndNotReachableWithOrWithoutAToken() throws Exception {
		assertThat(environment.getProperty("spring.h2.console.enabled", Boolean.class)).isFalse();

		assertThat(api.call(HttpMethod.GET, "/h2-console", null, null).status()).isEqualTo(401);
		assertThat(api.call(HttpMethod.GET, "/h2-console/", null, null).status()).isEqualTo(401);
		assertThat(api.call(HttpMethod.GET, "/h2-console", adminBearer, null).status()).isEqualTo(404);
		assertThat(api.call(HttpMethod.GET, "/h2-console/login.do", adminBearer, null).status()).isEqualTo(404);
	}

	@Test
	void onlyTheHealthActuatorEndpointIsExposedAndWithoutDetails() throws Exception {
		for (String endpoint : new String[] { "env", "beans", "mappings", "configprops", "heapdump", "metrics" }) {
			assertThat(api.call(HttpMethod.GET, "/actuator/" + endpoint, null, null).status()).isEqualTo(401);
			assertThat(api.call(HttpMethod.GET, "/actuator/" + endpoint, adminBearer, null).status()).isEqualTo(404);
		}

		ApiClient.Response health = api.call(HttpMethod.GET, "/actuator/health", null, null);

		assertThat(health.status()).isEqualTo(200);
		assertThat(health.json().get("status").asString()).isEqualTo("UP");
		assertThat(health.json().has("components")).isFalse();
		assertThat(health.json().has("details")).isFalse();
	}

	@Test
	void everyErrorStatusUsesOnlyTheSharedFormatAndNeverExposesAStackTrace() throws Exception {
		String vetBearer = api.login(testUsers.createVet().getUsername(), TestUsers.PASSWORD);
		MvcResult unsupportedMediaType = mockMvc.perform(post("/api/owners")
				.header(HttpHeaders.AUTHORIZATION, adminBearer).contentType(MediaType.TEXT_PLAIN).content("plain"))
				.andReturn();
		api.call(HttpMethod.POST, "/api/owners", adminBearer, Map.of("fullName", " ", "phone", "x"));
		api.call(HttpMethod.POST, "/api/owners", adminBearer, "{ this is not json");
		api.call(HttpMethod.GET, "/api/owners/not-a-number", adminBearer, null);
		api.call(HttpMethod.GET, "/api/owners", null, null);
		api.call(HttpMethod.GET, "/api/employees", vetBearer, null);
		api.call(HttpMethod.GET, "/api/owners/999999999", adminBearer, null);
		api.call(HttpMethod.GET, "/api/does-not-exist", adminBearer, null);
		api.call(HttpMethod.DELETE, "/api/search", adminBearer, null);
		api.call(HttpMethod.POST, "/api/auth/login", null, Map.of("username", "nobody", "password", "wrong-password"));
		api.call(HttpMethod.GET, "/test-errors/data-integrity", adminBearer, null);
		api.call(HttpMethod.GET, "/test-errors/optimistic-lock", adminBearer, null);
		api.call(HttpMethod.GET, "/test-errors/unexpected", adminBearer, null);

		assertThat(api.responseBodies()).hasSize(14);
		Set<Integer> statuses = new TreeSet<>();
		for (String body : api.responseBodies().stream().skip(2).toList()) {
			if (body.isBlank()) {
				continue;
			}
			Map<String, Object> json = errorFields(body);
			assertThat(json.keySet()).as(body).containsExactlyInAnyOrderElementsOf(ERROR_FIELDS);
			statuses.add(((Number) json.get("status")).intValue());
		}
		Map<String, Object> unsupported = errorFields(unsupportedMediaType.getResponse().getContentAsString());
		statuses.add(((Number) unsupported.get("status")).intValue());
		assertThat(unsupported.keySet()).containsExactlyInAnyOrderElementsOf(ERROR_FIELDS);

		assertThat(statuses).containsExactlyInAnyOrder(400, 401, 403, 404, 405, 409, 415, 500);
		api.assertNothingSensitiveWasReturned();
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> errorFields(String body) {
		return objectMapper.readValue(body, Map.class);
	}
}
