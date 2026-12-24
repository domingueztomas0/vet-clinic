package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.tomas.vetclinic.e2e.EndpointTable.Row;
import com.tomas.vetclinic.employee.Role;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Table-driven authorization sweep over every business endpoint (acceptance 3): no token gives 401 with the JSON error
 * body, a role that is not allowed gives 403, and an allowed role is never turned away. Rows send valid bodies and
 * arbitrary ids, because argument validation (400) runs before method security. The same table feeds a completeness
 * check against the real handler mappings, so a new endpoint cannot be forgotten.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthorizationSweepTest {

	private static final String APPLICATION_PACKAGE = "com.tomas.vetclinic";

	private static final String[] EXCLUDED_PATH_PREFIXES = { "/test-errors", "/test-security", "/actuator" };

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping handlerMapping;

	private String adminBearer;

	private String vetBearer;

	@BeforeAll
	void createTokens() {
		adminBearer = testUsers.adminBearer();
		vetBearer = testUsers.vetBearer();
	}

	static Stream<Row> protectedRows() {
		return EndpointTable.rows().stream().filter(row -> !row.publicEndpoint());
	}

	static Stream<Row> rowsWithARoleThatIsNotAllowed() {
		return protectedRows().filter(row -> row.allowedRoles().size() < Role.values().length);
	}

	private ResultActions call(Row row, String bearer) throws Exception {
		MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(row.method(), row.url());
		if (bearer != null) {
			request.header(HttpHeaders.AUTHORIZATION, bearer);
		}
		String body = row.body().get();
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(request);
	}

	private String bearerOf(Role role) {
		return role == Role.ADMIN ? adminBearer : vetBearer;
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("protectedRows")
	void returns401WithTheJsonErrorBodyWithoutAToken(Row row) throws Exception {
		call(row, null).andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.error").value("Unauthorized"))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.path").value(row.concretePath()))
				.andExpect(jsonPath("$.timestamp").isString())
				.andExpect(jsonPath("$.details").isArray());
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("rowsWithARoleThatIsNotAllowed")
	void returns403WithTheJsonErrorBodyForARoleThatIsNotAllowed(Row row) throws Exception {
		for (Role role : Role.values()) {
			if (!row.allows(role)) {
				call(row, bearerOf(role)).andExpect(status().isForbidden())
						.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
						.andExpect(jsonPath("$.status").value(403))
						.andExpect(jsonPath("$.error").value("Forbidden"))
						.andExpect(jsonPath("$.path").value(row.concretePath()))
						.andExpect(jsonPath("$.details").isArray());
			}
		}
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("protectedRows")
	void neverTurnsAnAllowedRoleAway(Row row) throws Exception {
		for (Role role : Role.values()) {
			if (row.allows(role)) {
				call(row, bearerOf(role)).andExpect(status().is(not(401))).andExpect(status().is(not(403)));
			}
		}
	}

	@Test
	void loginIsTheOnlyPublicEndpointAndNeedsNoToken() throws Exception {
		Set<String> publicRows = new TreeSet<>();
		EndpointTable.rows().stream().filter(Row::publicEndpoint).forEach(row -> publicRows.add(row.key()));
		assertThat(publicRows).containsExactly("POST /api/auth/login");

		Row login = EndpointTable.rows().stream().filter(Row::publicEndpoint).findFirst().orElseThrow();
		call(login, null).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("Invalid username or password"));
	}

	@Test
	void everyMappedEndpointHasARowInTheTable() {
		EndpointTable.assertEveryMappedEndpointHasARow(mappedEndpoints(), EndpointTable.keys());
	}

	@Test
	void everyRowOfTheTableIsAMappedEndpoint() {
		assertThat(EndpointTable.rowsWithoutAMapping(mappedEndpoints(), EndpointTable.keys()))
				.as("rows of the table without a mapping").isEmpty();
	}

	@Test
	void theTableHasOneRowPerEndpoint() {
		assertThat(EndpointTable.rows()).hasSameSizeAs(EndpointTable.keys());
	}

	/** {@code METHOD path} of every handler method of the application's controllers, probes and actuator excluded. */
	private Set<String> mappedEndpoints() {
		Set<String> endpoints = new TreeSet<>();
		for (var entry : handlerMapping.getHandlerMethods().entrySet()) {
			RequestMappingInfo info = entry.getKey();
			HandlerMethod handler = entry.getValue();
			if (!handler.getBeanType().getName().startsWith(APPLICATION_PACKAGE)) {
				continue;
			}
			Set<String> methods = new TreeSet<>();
			info.getMethodsCondition().getMethods().forEach(method -> methods.add(method.name()));
			if (methods.isEmpty()) {
				methods.add("ANY");
			}
			for (String path : info.getPathPatternsCondition().getPatternValues()) {
				if (isExcluded(path)) {
					continue;
				}
				methods.forEach(method -> endpoints.add(method + " " + path));
			}
		}
		assertThat(endpoints).as("the controllers of the application were found").isNotEmpty();
		return endpoints;
	}

	private static boolean isExcluded(String path) {
		for (String prefix : EXCLUDED_PATH_PREFIXES) {
			if (path.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}
}
