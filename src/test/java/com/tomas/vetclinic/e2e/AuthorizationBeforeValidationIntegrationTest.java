package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import com.tomas.vetclinic.e2e.ClinicScenario.Catalog;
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
 * QA-02: on ADMIN-only write endpoints a VET gets 403 before the request body is read or validated.
 */
@IntegrationTest
class AuthorizationBeforeValidationIntegrationTest {

	private static final String INVALID_BODY = "{}";
	private static final String MALFORMED_BODY = "{\"fullName\": ";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TestUsers testUsers;

	private record Endpoint(HttpMethod method, String path) {
		@Override
		public String toString() {
			return method + " " + path;
		}
	}

	private List<Endpoint> adminOnlyWriteEndpointsWithBody(ClinicScenario clinic) throws Exception {
		Client client = clinic.registerClient();
		Catalog catalog = clinic.createCatalog("50.00", "10.00");
		long appointmentId = clinic.book(client);
		List<Endpoint> endpoints = new ArrayList<>();
		endpoints.add(new Endpoint(HttpMethod.POST, "/api/owners"));
		endpoints.add(new Endpoint(HttpMethod.PUT, "/api/owners/" + client.ownerId()));
		endpoints.add(new Endpoint(HttpMethod.POST, "/api/owners/" + client.ownerId() + "/pets"));
		endpoints.add(new Endpoint(HttpMethod.PUT, "/api/pets/" + client.petId()));
		endpoints.add(new Endpoint(HttpMethod.POST, "/api/employees"));
		endpoints.add(new Endpoint(HttpMethod.PUT, "/api/employees/" + clinic.vetId));
		endpoints.add(new Endpoint(HttpMethod.POST, "/api/services"));
		endpoints.add(new Endpoint(HttpMethod.PUT, "/api/services/" + catalog.serviceId()));
		endpoints.add(new Endpoint(HttpMethod.POST, "/api/medications"));
		endpoints.add(new Endpoint(HttpMethod.PUT, "/api/medications/" + catalog.medicationId()));
		endpoints.add(new Endpoint(HttpMethod.POST, "/api/appointments"));
		endpoints.add(new Endpoint(HttpMethod.POST, "/api/appointments/" + appointmentId + "/payments"));
		return endpoints;
	}

	@Test
	void returns403ForAVetSendingAnInvalidBodyToAnAdminOnlyWriteEndpoint() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);

		for (Endpoint endpoint : adminOnlyWriteEndpointsWithBody(clinic)) {
			ApiClient.Response response = clinic.api.call(endpoint.method(), endpoint.path(), clinic.vetBearer,
					INVALID_BODY);

			assertThat(response.status()).as("%s -> %s", endpoint, response.content()).isEqualTo(403);
			assertThat(response.json().get("message").asString()).isEqualTo("Access is denied");
			assertThat(response.json().get("details").size()).isZero();
		}
	}

	@Test
	void returns403ForAVetSendingAMalformedBodyToAnAdminOnlyWriteEndpoint() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);

		for (Endpoint endpoint : adminOnlyWriteEndpointsWithBody(clinic)) {
			ApiClient.Response response = clinic.api.call(endpoint.method(), endpoint.path(), clinic.vetBearer,
					MALFORMED_BODY);

			assertThat(response.status()).as("%s -> %s", endpoint, response.content()).isEqualTo(403);
		}
	}

	@Test
	void returns403ForAVetSendingTheQaReproductionBodiesToOwnersAndEmployees() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);

		clinic.api.post(403, "/api/owners", clinic.vetBearer, "{\"fullName\":\"\",\"phone\":\"\"}");
		clinic.api.post(403, "/api/employees", clinic.vetBearer, "{\"fullName\":\"Dr X\",\"username\":\"drx-user\","
				+ "\"password\":\"Passw0rd!123\",\"role\":\"ADMIN\",\"specialization\":\"Surgeon\"}");
	}

	@Test
	void stillReturns400ForAnAdminSendingAnInvalidBody() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);

		for (Endpoint endpoint : adminOnlyWriteEndpointsWithBody(clinic)) {
			ApiClient.Response response = clinic.api.call(endpoint.method(), endpoint.path(), clinic.adminBearer,
					INVALID_BODY);

			assertThat(response.status()).as("%s -> %s", endpoint, response.content()).isEqualTo(400);
			JsonNode error = response.json();
			assertThat(error.get("message").asString()).isEqualTo("Validation failed");
		}
	}

	@Test
	void returns401ForARequestWithoutATokenBeforeValidatingTheBody() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);

		clinic.api.post(401, "/api/owners", null, INVALID_BODY);
	}
}
