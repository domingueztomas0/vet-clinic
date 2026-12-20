package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.tomas.vetclinic.support.ApiClient;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import tools.jackson.databind.ObjectMapper;

/**
 * Table-driven sweep over every business endpoint: no token gives 401, a role that is not allowed gets 403, and a
 * role that is allowed is never rejected by security. A second test fails when a mapped endpoint is missing from the
 * table, so a new endpoint cannot ship without an authorization rule.
 */
@IntegrationTest
class AuthorizationSweepIntegrationTest {

	private static final String ADMIN = "ADMIN";
	private static final String VET = "VET";
	private static final long MISSING_ID = 999_999_999L;
	private static final AtomicLong SEQUENCE = new AtomicLong(990_000_000L);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping handlerMapping;

	private ApiClient api;
	private String adminBearer;
	private String vetBearer;

	@BeforeEach
	void logIn() throws Exception {
		api = new ApiClient(mockMvc, objectMapper);
		adminBearer = api.login(testUsers.createAdmin().getUsername(), TestUsers.PASSWORD);
		vetBearer = api.login(testUsers.createVet().getUsername(), TestUsers.PASSWORD);
	}

	record Endpoint(HttpMethod method, String pattern, Supplier<Object> body, Set<String> roles) {

		String path() {
			return pattern.replaceAll("\\{[^}]+}", String.valueOf(MISSING_ID));
		}

		@Override
		public String toString() {
			return method + " " + pattern + " " + roles;
		}
	}

	static Stream<Arguments> endpoints() {
		Set<String> adminOnly = Set.of(ADMIN);
		Set<String> vetOnly = Set.of(VET);
		Set<String> both = Set.of(ADMIN, VET);
		return Stream.of(
				endpoint(HttpMethod.POST, "/api/employees", AuthorizationSweepIntegrationTest::employeeBody, adminOnly),
				endpoint(HttpMethod.GET, "/api/employees", null, adminOnly),
				endpoint(HttpMethod.GET, "/api/employees/{id}", null, adminOnly),
				endpoint(HttpMethod.PUT, "/api/employees/{id}", AuthorizationSweepIntegrationTest::employeeBody,
						adminOnly),
				endpoint(HttpMethod.DELETE, "/api/employees/{id}", null, adminOnly),

				endpoint(HttpMethod.POST, "/api/owners", AuthorizationSweepIntegrationTest::ownerBody, adminOnly),
				endpoint(HttpMethod.GET, "/api/owners", null, both),
				endpoint(HttpMethod.GET, "/api/owners/{id}", null, both),
				endpoint(HttpMethod.PUT, "/api/owners/{id}", AuthorizationSweepIntegrationTest::ownerBody, adminOnly),
				endpoint(HttpMethod.DELETE, "/api/owners/{id}", null, adminOnly),

				endpoint(HttpMethod.POST, "/api/owners/{ownerId}/pets", AuthorizationSweepIntegrationTest::petBody,
						adminOnly),
				endpoint(HttpMethod.GET, "/api/owners/{ownerId}/pets", null, both),
				endpoint(HttpMethod.GET, "/api/pets", null, both),
				endpoint(HttpMethod.GET, "/api/pets/{id}", null, both),
				endpoint(HttpMethod.PUT, "/api/pets/{id}", AuthorizationSweepIntegrationTest::petBody, adminOnly),
				endpoint(HttpMethod.DELETE, "/api/pets/{id}", null, adminOnly),
				endpoint(HttpMethod.GET, "/api/pets/{petId}/history", null, both),

				endpoint(HttpMethod.POST, "/api/services", AuthorizationSweepIntegrationTest::serviceBody, adminOnly),
				endpoint(HttpMethod.GET, "/api/services", null, both),
				endpoint(HttpMethod.GET, "/api/services/{id}", null, both),
				endpoint(HttpMethod.PUT, "/api/services/{id}", AuthorizationSweepIntegrationTest::serviceBody,
						adminOnly),
				endpoint(HttpMethod.DELETE, "/api/services/{id}", null, adminOnly),

				endpoint(HttpMethod.POST, "/api/medications", AuthorizationSweepIntegrationTest::medicationBody,
						adminOnly),
				endpoint(HttpMethod.GET, "/api/medications", null, both),
				endpoint(HttpMethod.GET, "/api/medications/{id}", null, both),
				endpoint(HttpMethod.PUT, "/api/medications/{id}", AuthorizationSweepIntegrationTest::medicationBody,
						adminOnly),
				endpoint(HttpMethod.DELETE, "/api/medications/{id}", null, adminOnly),

				endpoint(HttpMethod.GET, "/api/search?q=sweep", null, both),
				endpoint(HttpMethod.GET, "/api/audit-logs", null, adminOnly),

				endpoint(HttpMethod.POST, "/api/appointments", AuthorizationSweepIntegrationTest::appointmentBody,
						adminOnly),
				endpoint(HttpMethod.GET, "/api/appointments", null, both),
				endpoint(HttpMethod.GET, "/api/appointments/{id}", null, both),
				endpoint(HttpMethod.POST, "/api/appointments/{id}/transitions",
						() -> Map.of("targetStatus", "CHECKED_IN"), both),
				endpoint(HttpMethod.PATCH, "/api/appointments/{id}/clinical-notes",
						() -> Map.of("diagnosis", "Sweep"), vetOnly),
				endpoint(HttpMethod.POST, "/api/appointments/{id}/line-items",
						() -> Map.of("serviceId", MISSING_ID, "quantity", 1), vetOnly),
				endpoint(HttpMethod.DELETE, "/api/appointments/{id}/line-items/{itemId}", null, vetOnly),
				endpoint(HttpMethod.POST, "/api/appointments/{id}/prescriptions",
						() -> Map.of("medicationId", MISSING_ID, "dosage", "1", "frequency", "daily",
								"courseDays", 1),
						vetOnly),
				endpoint(HttpMethod.DELETE, "/api/appointments/{id}/prescriptions/{prescriptionId}", null, vetOnly),
				endpoint(HttpMethod.POST, "/api/appointments/{id}/payments",
						() -> Map.of("amount", 1), adminOnly),
				endpoint(HttpMethod.GET, "/api/appointments/{id}/payments", null, both));
	}

	private static Arguments endpoint(HttpMethod method, String pattern, Supplier<Object> body, Set<String> roles) {
		return Arguments.of(new Endpoint(method, pattern, body, roles));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("endpoints")
	void returns401WithoutATokenOnEveryBusinessEndpoint(Endpoint endpoint) throws Exception {
		ApiClient.Response response = api.call(endpoint.method(), endpoint.path(), null, body(endpoint));

		assertThat(response.status()).isEqualTo(401);
		assertThat(response.json().get("status").asInt()).isEqualTo(401);
		assertThat(response.json().get("error").asString()).isEqualTo("Unauthorized");
		assertThat(response.json().has("details")).isTrue();
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("endpoints")
	void returns403ForTheRoleThatIsNotAllowedAndNeverForTheAllowedRole(Endpoint endpoint) throws Exception {
		for (String role : List.of(ADMIN, VET)) {
			String bearer = role.equals(ADMIN) ? adminBearer : vetBearer;
			ApiClient.Response response = api.call(endpoint.method(), endpoint.path(), bearer, body(endpoint));
			if (endpoint.roles().contains(role)) {
				assertThat(response.status()).as("%s as %s", endpoint, role).isNotIn(401, 403);
			}
			else {
				assertThat(response.status()).as("%s as %s", endpoint, role).isEqualTo(403);
				assertThat(response.json().get("error").asString()).isEqualTo("Forbidden");
				assertThat(response.json().has("details")).isTrue();
			}
		}
	}

	@Test
	void everyMappedApiEndpointIsCoveredByTheSweepTable() {
		Set<String> mapped = new TreeSet<>();
		for (var entry : handlerMapping.getHandlerMethods().entrySet()) {
			RequestMappingInfo info = entry.getKey();
			HandlerMethod handler = entry.getValue();
			if (!handler.getBeanType().getName().startsWith("com.tomas.vetclinic")
					|| handler.getBeanType().getName().contains(".common.")) {
				continue;
			}
			for (String pattern : info.getPathPatternsCondition().getPatternValues()) {
				for (var method : info.getMethodsCondition().getMethods()) {
					mapped.add(method.asHttpMethod() + " " + pattern);
				}
			}
		}
		Set<String> covered = new HashSet<>();
		endpoints().map(arguments -> (Endpoint) arguments.get()[0])
				.forEach(endpoint -> covered.add(endpoint.method() + " " + endpoint.pattern().replaceAll("\\?.*", "")));
		mapped.remove("POST /api/auth/login");

		assertThat(mapped).isNotEmpty().isEqualTo(new TreeSet<>(covered));
	}

	private static Object body(Endpoint endpoint) {
		return endpoint.body() == null ? null : endpoint.body().get();
	}

	private static Object employeeBody() {
		return Map.of("fullName", "Sweep Employee", "username", "sweep" + SEQUENCE.incrementAndGet(),
				"password", "Passw0rd!123", "role", "VET");
	}

	private static Object ownerBody() {
		return Map.of("fullName", "Sweep Owner", "phone", String.valueOf(SEQUENCE.incrementAndGet()));
	}

	private static Object petBody() {
		return Map.of("name", "Sweep Pet", "species", "DOG");
	}

	private static Object serviceBody() {
		return Map.of("code", "SWEEP-" + SEQUENCE.incrementAndGet(), "name", "Sweep service",
				"durationMinutes", 10, "price", 1);
	}

	private static Object medicationBody() {
		return Map.of("sku", "SWEEP-" + SEQUENCE.incrementAndGet(), "name", "Sweep medication",
				"purchasePrice", 1, "salePrice", 2);
	}

	private static Object appointmentBody() {
		return Map.of("petId", MISSING_ID, "vetId", MISSING_ID, "dateTime", "2033-03-01T10:00:00",
				"complaint", "Sweep");
	}
}
