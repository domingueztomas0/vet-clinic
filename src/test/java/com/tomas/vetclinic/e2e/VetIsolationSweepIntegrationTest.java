package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import com.tomas.vetclinic.e2e.ClinicScenario.Catalog;
import com.tomas.vetclinic.e2e.ClinicScenario.Client;
import com.tomas.vetclinic.e2e.ClinicScenario.StaffMember;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * A VET who is not assigned to an appointment can neither read nor change it through any appointment-scoped endpoint.
 * Lists and the pet history are filtered instead of rejected.
 */
@IntegrationTest
class VetIsolationSweepIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TestUsers testUsers;

	@Test
	void aVetWhoIsNotAssignedGets403OnEveryAppointmentEndpointAndChangesNothing() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);
		Client client = clinic.registerClient();
		Catalog catalog = clinic.createCatalog("50.00", "10.00");
		StaffMember intruder = clinic.addVet();
		long id = clinic.book(client);
		clinic.forward(clinic.adminBearer, id, "CHECKED_IN", null);
		clinic.forward(clinic.vetBearer, id, "IN_PROGRESS", null);
		long itemId = clinic.addServiceLine(id, catalog.serviceId(), 1).get("lineItems").get(0).get("id").asLong();
		long prescriptionId = clinic.addPrescription(id, catalog.medicationId()).get("prescriptions").get(0)
				.get("id").asLong();
		JsonNode before = clinic.appointment(id, clinic.vetBearer);
		int auditBefore = auditRows(clinic, id);
		String base = "/api/appointments/" + id;
		String other = intruder.bearer();

		clinic.api.get(403, base, other);
		clinic.api.expect(403, HttpMethod.PATCH, base + "/clinical-notes", other,
				Map.of("diagnosis", "Hijacked", "anamnesis", "Hijacked", "examinationNotes", "Hijacked"));
		clinic.api.post(403, base + "/transitions", other, Map.of("targetStatus", "ON_HOLD", "reason", "Not mine"));
		clinic.api.post(403, base + "/transitions", other, Map.of("targetStatus", "READY"));
		clinic.api.post(403, base + "/transitions", other, Map.of("targetStatus", "CANCELLED", "reason", "Not mine"));
		clinic.api.post(403, base + "/line-items", other, Map.of("serviceId", catalog.serviceId(), "quantity", 5));
		clinic.api.expect(403, HttpMethod.DELETE, base + "/line-items/" + itemId, other, null);
		clinic.api.post(403, base + "/prescriptions", other, Map.of("medicationId", catalog.medicationId(),
				"dosage", "9", "frequency", "hourly", "courseDays", 30));
		clinic.api.expect(403, HttpMethod.DELETE, base + "/prescriptions/" + prescriptionId, other, null);
		clinic.api.get(403, base + "/payments", other);
		clinic.api.post(403, base + "/payments", other, Map.of("amount", new BigDecimal("1.00")));

		JsonNode after = clinic.appointment(id, clinic.vetBearer);
		assertThat(after).isEqualTo(before);
		assertThat(after.get("status").asString()).isEqualTo("IN_PROGRESS");
		assertThat(after.get("diagnosis").isNull()).isTrue();
		assertThat(after.get("lineItems").size()).isEqualTo(1);
		assertThat(after.get("prescriptions").size()).isEqualTo(1);
		assertThat(auditRows(clinic, id)).isEqualTo(auditBefore).isEqualTo(3);
		clinic.api.get(200, base + "/payments", clinic.vetBearer);
		clinic.api.assertNothingSensitiveWasReturned();
	}

	@Test
	void listsAndPetHistoryAreFilteredForAVetWhoIsNotAssigned() throws Exception {
		ClinicScenario clinic = ClinicScenario.start(mockMvc, objectMapper, testUsers);
		Client client = clinic.registerClient();
		StaffMember intruder = clinic.addVet();
		long id = clinic.book(client);
		String own = clinic.vetBearer;
		String other = intruder.bearer();

		assertThat(contentSize(clinic.api.get(200, "/api/appointments?petId=" + client.petId(), own))).isEqualTo(1);
		assertThat(contentSize(clinic.api.get(200, "/api/appointments?petId=" + client.petId(), other))).isZero();
		assertThat(contentSize(clinic.api.get(200, "/api/appointments?vetId=" + clinic.vetId, other))).isZero();
		assertThat(contentSize(clinic.api.get(200, "/api/appointments?status=BOOKED&petId=" + client.petId(), other)))
				.isZero();
		assertThat(contentSize(clinic.api.get(200, "/api/appointments?vetId=" + intruder.id(), other))).isZero();

		JsonNode ownHistory = clinic.api.get(200, "/api/pets/" + client.petId() + "/history", own);
		assertThat(ownHistory.get("content").get(0).get("id").asLong()).isEqualTo(id);
		JsonNode otherHistory = clinic.api.get(200, "/api/pets/" + client.petId() + "/history", other);
		assertThat(contentSize(otherHistory)).isZero();
		assertThat(otherHistory.get("page").get("totalElements").asInt()).isZero();
		assertThat(contentSize(clinic.api.get(200, "/api/pets/" + client.petId() + "/history", clinic.adminBearer)))
				.isEqualTo(1);
		clinic.api.assertNothingSensitiveWasReturned();
	}

	private int auditRows(ClinicScenario clinic, long appointmentId) throws Exception {
		return clinic.api.get(200, "/api/audit-logs?entityType=APPOINTMENT&entityId=" + appointmentId,
				clinic.adminBearer).get("page").get("totalElements").asInt();
	}

	private static int contentSize(JsonNode page) {
		return page.get("content").size();
	}
}
