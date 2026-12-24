package com.tomas.vetclinic.common;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class PagingAndSortingHardeningTest {

	private static final String[] LIST_ENDPOINTS = { "/api/employees", "/api/owners", "/api/pets", "/api/services",
			"/api/medications", "/api/audit-logs", "/api/appointments" };

	@Autowired
	private MockMvc mockMvc;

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

	private long createOwner() throws Exception {
		String body = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.post("/api/owners")
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer())
				.contentType("application/json")
				.content("{\"fullName\":\"Sort Owner\",\"phone\":\"555-0100\",\"email\":\"sort-"
						+ java.util.UUID.randomUUID() + "@example.com\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return com.jayway.jsonpath.JsonPath.parse(body).read("$.id", Long.class);
	}
}
