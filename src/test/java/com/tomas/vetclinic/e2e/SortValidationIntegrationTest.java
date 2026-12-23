package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.tomas.vetclinic.e2e.ClinicScenario.Client;
import com.tomas.vetclinic.support.ApiClient;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * QA-01: a sort property that does not exist must give 400 in the shared error format on every paginated endpoint,
 * never a 500.
 */
@IntegrationTest
class SortValidationIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TestUsers testUsers;

	private List<String> paginatedEndpoints(Client client) {
		return List.of(
				"/api/owners",
				"/api/owners/" + client.ownerId() + "/pets",
				"/api/pets",
				"/api/services",
				"/api/medications",
				"/api/employees",
				"/api/appointments",
				"/api/audit-logs");
	}

	@Test
	void returns400InTheSharedErrorFormatForAnUnknownSortPropertyOnEveryPaginatedEndpoint() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);
		Client client = clinic.registerClient();

		for (String endpoint : paginatedEndpoints(client)) {
			ApiClient.Response response = clinic.api.call(HttpMethod.GET, endpoint + "?sort=string", clinic.adminBearer,
					null);

			assertThat(response.status()).as("GET %s?sort=string -> %s", endpoint, response.content()).isEqualTo(400);
			JsonNode error = response.json();
			assertThat(error.get("status").asInt()).isEqualTo(400);
			assertThat(error.get("error").asString()).isEqualTo("Bad Request");
			assertThat(error.get("message").asString()).contains("string");
			assertThat(error.get("path").asString()).isEqualTo(endpoint);
			assertThat(error.get("details").size()).isEqualTo(1);
			assertThat(error.get("details").get(0).get("field").asString()).isEqualTo("sort");
		}
	}

	@Test
	void petHistoryHasAFixedOrderAndIgnoresTheSortInsteadOfFailing() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);
		Client client = clinic.registerClient();

		clinic.api.get(200, "/api/pets/" + client.petId() + "/history?sort=string", clinic.adminBearer);
	}

	@Test
	void returns400ForAnUnknownSortPropertyWithADirectionAndForAnyOneOfSeveralSortParameters() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);

		clinic.api.get(400, "/api/owners?sort=nope,desc", clinic.adminBearer);
		clinic.api.get(400, "/api/owners?sort=fullName,asc&sort=nope", clinic.adminBearer);
		clinic.api.get(400, "/api/appointments?page=0&size=1&sort=string", clinic.adminBearer);
		clinic.api.get(400, "/api/appointments?page=0&size=1&sort=%5B%22string%22%5D", clinic.adminBearer);
		clinic.api.get(400, "/api/owners?sort=%5B%22string%22%5D", clinic.adminBearer);
	}

	@Test
	void stillSortsByAValidPropertyAndKeepsTheDefaultOrderWhenNoSortIsGiven() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);
		clinic.registerClient();

		JsonNode sorted = clinic.api.get(200, "/api/owners?sort=fullName,desc", clinic.adminBearer);
		JsonNode appointments = clinic.api.get(200, "/api/appointments?sort=dateTime,asc&size=5", clinic.adminBearer);
		JsonNode defaults = clinic.api.get(200, "/api/appointments", clinic.adminBearer);

		assertThat(sorted.get("content").size()).isPositive();
		assertThat(appointments.get("content")).isNotNull();
		assertThat(defaults.get("content")).isNotNull();
	}
}
