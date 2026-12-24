package com.tomas.vetclinic.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest
@AutoConfigureMockMvc
class PagingAndSortingHardeningTest {

	private static final String[] LIST_ENDPOINTS = { "/api/employees", "/api/owners", "/api/pets", "/api/services",
			"/api/medications", "/api/audit-logs", "/api/appointments" };

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	@org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping handlerMapping;

	@Autowired
	private TestUsers testUsers;

	static Stream<String> listEndpoints() {
		return Stream.of(LIST_ENDPOINTS);
	}

	static Stream<Arguments> validSorts() {
		return Stream.of(Arguments.of("/api/owners?sort=fullName,desc"),
				Arguments.of("/api/appointments?sort=dateTime,asc"), Arguments.of("/api/audit-logs?sort=id,asc"),
				Arguments.of("/api/pets?sort=name"), Arguments.of("/api/employees?sort=username,asc"),
				Arguments.of("/api/services?sort=code,desc"), Arguments.of("/api/medications?sort=sku"),
				Arguments.of("/api/audit-logs?sort=timestamp,desc"), Arguments.of("/api/appointments?sort=status"));
	}

	private ResultActions call(String url, String bearer) throws Exception {
		return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	@ParameterizedTest
	@MethodSource("listEndpoints")
	void returns400NamingTheUnknownSortPropertyOnEveryList(String endpoint) throws Exception {
		call(endpoint + "?sort=bogus", testUsers.adminBearer())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.error").value("Bad Request"))
				.andExpect(jsonPath("$.message", containsString("bogus")))
				.andExpect(jsonPath("$.path").value(endpoint))
				.andExpect(jsonPath("$.timestamp").exists())
				.andExpect(jsonPath("$.details").isArray());
	}

	@ParameterizedTest
	@MethodSource("listEndpoints")
	void returns400WhenSortingByASensitiveOrNestedPath(String endpoint) throws Exception {
		for (String property : new String[] { "password", "owner.password", "vet.password" }) {
			call(endpoint + "?sort=" + property + ",desc", testUsers.adminBearer())
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.message", containsString(property)));
		}
	}

	@Test
	void returns400NamingTheOwnerPetsUnknownSortProperty() throws Exception {
		long ownerId = createOwner();
		call("/api/owners/" + ownerId + "/pets?sort=bogus", testUsers.adminBearer())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message", containsString("bogus")));
	}

	@ParameterizedTest
	@MethodSource("validSorts")
	void returns200ForAValidSort(String url) throws Exception {
		call(url, testUsers.adminBearer()).andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(strings = { "/api/owners", "/api/appointments", "/api/audit-logs" })
	void clampsAnOversizedPageSizeToTheMaximum(String endpoint) throws Exception {
		call(endpoint + "?size=100000", testUsers.adminBearer())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.page.size", lessThanOrEqualTo(100)));
	}

	@Test
	void returns400WhenAVetSortsAppointmentsByAnUnknownProperty() throws Exception {
		call("/api/appointments?sort=bogus", testUsers.vetBearer())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message", containsString("bogus")));
	}

	@Test
	void returns400WhenAVetSortsAppointmentsOfAnotherVetByAnUnknownProperty() throws Exception {
		call("/api/appointments?sort=bogus&vetId=" + Long.MAX_VALUE, testUsers.vetBearer())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message", containsString("bogus")));
	}

	// ---- every handler with a Pageable parameter, including the pet history ------------------------------------

	/**
	 * Every endpoint that takes a {@code Pageable}, as {@code GET path}. A completeness test below fails when a mapped
	 * handler with a {@code Pageable} parameter is missing here, so a new list cannot skip the sort and size checks.
	 */
	private static final List<String> PAGEABLE_ENDPOINTS = List.of("GET /api/employees", "GET /api/owners",
			"GET /api/owners/{ownerId}/pets", "GET /api/pets", "GET /api/pets/{petId}/history", "GET /api/services",
			"GET /api/medications", "GET /api/audit-logs", "GET /api/appointments");

	static Stream<String> pageableEndpoints() {
		return PAGEABLE_ENDPOINTS.stream();
	}

	@Test
	void everyHandlerWithAPageableParameterIsInTheTable() {
		Set<String> tableKeys = new TreeSet<>();
		PAGEABLE_ENDPOINTS.forEach(endpoint -> tableKeys.add(normalize(endpoint)));
		List<String> missing = new ArrayList<>();
		for (var entry : handlerMapping.getHandlerMethods().entrySet()) {
			HandlerMethod handler = entry.getValue();
			boolean paged = Arrays.stream(handler.getMethodParameters())
					.anyMatch(parameter -> Pageable.class.isAssignableFrom(parameter.getParameterType()));
			if (!paged || !handler.getBeanType().getName().startsWith("com.tomas.vetclinic")
					|| entry.getKey().getPathPatternsCondition().getPatternValues().stream()
							.allMatch(path -> path.startsWith("/test-"))) {
				continue;
			}
			for (String path : entry.getKey().getPathPatternsCondition().getPatternValues()) {
				for (var method : entry.getKey().getMethodsCondition().getMethods()) {
					String endpoint = method.name() + " " + path;
					if (!tableKeys.contains(normalize(endpoint))) {
						missing.add(endpoint);
					}
				}
			}
		}

		assertThat(missing).as("paginated endpoints missing from the sort and size table").isEmpty();
	}

	@Test
	void theTableOnlyHoldsEndpointsThatTakeAPageable() {
		Set<String> paged = new TreeSet<>();
		for (var entry : handlerMapping.getHandlerMethods().entrySet()) {
			if (Arrays.stream(entry.getValue().getMethodParameters())
					.anyMatch(parameter -> Pageable.class.isAssignableFrom(parameter.getParameterType()))) {
				for (String path : entry.getKey().getPathPatternsCondition().getPatternValues()) {
					entry.getKey().getMethodsCondition().getMethods()
							.forEach(method -> paged.add(normalize(method.name() + " " + path)));
				}
			}
		}

		assertThat(paged).containsAll(PAGEABLE_ENDPOINTS.stream().map(PagingAndSortingHardeningTest::normalize).toList());
	}

	@ParameterizedTest
	@MethodSource("pageableEndpoints")
	void returns400NamingBogusAndNestedSortPropertiesOnEveryPageableHandler(String endpoint) throws Exception {
		String path = resolve(endpoint);
		String admin = testUsers.adminBearer();

		for (String property : new String[] { "bogus", "owner.password" }) {
			call(path + "?sort=" + property, admin).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.status").value(400))
					.andExpect(jsonPath("$.message", containsString(property)))
					.andExpect(jsonPath("$.path").value(path));
		}
	}

	@ParameterizedTest
	@MethodSource("pageableEndpoints")
	void clampsAnOversizedPageSizeOnEveryPageableHandler(String endpoint) throws Exception {
		call(resolve(endpoint) + "?size=100000", testUsers.adminBearer()).andExpect(status().isOk())
				.andExpect(jsonPath("$.page.size", lessThanOrEqualTo(100)));
	}

	@Test
	void returns400ForAVetSortingThePetHistoryByAnUnknownProperty() throws Exception {
		String history = resolve("GET /api/pets/{petId}/history");

		call(history + "?sort=bogus", testUsers.vetBearer()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message", containsString("bogus")));
	}

	/** The path of a {@code GET path} table entry, with the owner and pet variables replaced by real records. */
	private String resolve(String endpoint) throws Exception {
		String path = endpoint.substring("GET ".length());
		if (!path.contains("{")) {
			return path;
		}
		long ownerId = createOwner();
		long petId = createPet(ownerId);
		return path.replace("{ownerId}", String.valueOf(ownerId)).replace("{petId}", String.valueOf(petId));
	}

	private static String normalize(String endpoint) {
		return endpoint.replaceAll("\\{[^}]+}", "{}");
	}

	private long createPet(long ownerId) throws Exception {
		String body = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.post("/api/owners/" + ownerId + "/pets")
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer())
				.contentType("application/json")
				.content("{\"name\":\"Sort Pet " + java.util.UUID.randomUUID() + "\",\"species\":\"CAT\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.parse(body).read("$.id", Long.class);
	}

	private long createOwner() throws Exception {
		String body = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.post("/api/owners")
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer())
				.contentType("application/json")
				.content("{\"fullName\":\"Sort Owner\",\"phone\":\""
						+ java.util.concurrent.ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L)
						+ "\",\"email\":\"sort-" + java.util.UUID.randomUUID() + "@example.com\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.parse(body).read("$.id", Long.class);
	}
}
