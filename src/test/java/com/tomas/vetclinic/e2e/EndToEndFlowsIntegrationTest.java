package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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
 * One end-to-end test per main flow of TASK.md section 6, with real HTTP calls and tokens from the login endpoint,
 * plus the audit consistency check over a complete visit.
 */
@IntegrationTest
class EndToEndFlowsIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TestUsers testUsers;

	private ClinicScenario scenario() throws Exception {
		return ClinicScenario.start(mockMvc, objectMapper, testUsers);
	}

	@Test
	void flowRegisterAClientWithTwoPetsAndRejectDuplicatesAndVetWrites() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();

		clinic.api.post(201, "/api/owners/" + client.ownerId() + "/pets", clinic.adminBearer,
				Map.of("name", "Second pet", "species", "CAT"));
		clinic.api.post(409, "/api/owners", clinic.adminBearer,
				Map.of("fullName", "Someone Else", "phone", client.phone()));
		clinic.api.post(409, "/api/owners/" + client.ownerId() + "/pets", clinic.adminBearer,
				Map.of("name", "Clone", "species", "DOG", "chipNumber", client.chip()));
		clinic.api.post(400, "/api/owners", clinic.adminBearer, Map.of("fullName", " ", "phone", "123456789"));
		clinic.api.post(403, "/api/owners", clinic.vetBearer, Map.of("fullName", "Vet Made", "phone", "5551234567"));

		JsonNode pets = clinic.api.get(200, "/api/owners/" + client.ownerId() + "/pets", clinic.vetBearer);
		assertThat(pets.size()).isEqualTo(2);
		JsonNode owner = clinic.api.get(200, "/api/owners/" + client.ownerId(), clinic.vetBearer);
		assertThat(owner.get("phone").asString()).isEqualTo(client.phone());
		clinic.api.assertNothingSensitiveWasReturned();
	}

	@Test
	void flowBookAVisitStartsBookedAndIsVisibleOnlyToTheAssignedVet() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		StaffMember otherVet = clinic.addVet();

		long id = clinic.book(client);

		JsonNode appointment = clinic.appointment(id, clinic.vetBearer);
		assertThat(appointment.get("status").asString()).isEqualTo("BOOKED");
		assertThat(appointment.get("responsibleAdminId").asLong()).isEqualTo(clinic.adminId);
		assertThat(appointment.get("vet").get("id").asLong()).isEqualTo(clinic.vetId);
		assertThat(appointment.get("pet").get("id").asLong()).isEqualTo(client.petId());
		assertThat(appointment.get("total").decimalValue()).isEqualByComparingTo("0.00");
		assertThat(appointment.get("balance").decimalValue()).isEqualByComparingTo("0.00");
		assertThat(ids(clinic.api.get(200, "/api/appointments?vetId=" + clinic.vetId, clinic.vetBearer)))
				.contains(id);
		assertThat(ids(clinic.api.get(200, "/api/appointments?petId=" + client.petId(), otherVet.bearer())))
				.isEmpty();
		clinic.api.get(403, "/api/appointments/" + id, otherVet.bearer());
		clinic.api.post(403, "/api/appointments", clinic.vetBearer, Map.of("petId", client.petId(),
				"vetId", clinic.vetId, "dateTime", "2033-03-01T10:00:00", "complaint", "Vet cannot book"));
		clinic.api.assertNothingSensitiveWasReturned();
	}

	@Test
	void flowRunAVisitWithOnHoldThenDischargePayAndClose() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		Catalog catalog = clinic.createCatalog("50.00", "10.00");

		long id = clinic.runCompleteVisit(client, catalog, false);

		JsonNode closed = clinic.appointment(id, clinic.adminBearer);
		assertThat(closed.get("status").asString()).isEqualTo("CLOSED");
		assertThat(closed.get("diagnosis").asString()).isEqualTo("Sprained paw");
		assertThat(closed.get("anamnesis").asString()).isEqualTo("Limping for three days");
		assertThat(closed.get("total").decimalValue()).isEqualByComparingTo("130.00");
		assertThat(closed.get("balance").decimalValue()).isEqualByComparingTo("0.00");
		assertThat(closed.get("lineItems").size()).isEqualTo(2);
		assertThat(closed.get("prescriptions").size()).isEqualTo(1);
		assertThat(closed.get("payments").size()).isEqualTo(2);
		clinic.rejectTransition(clinic.adminBearer, id, "PAID", null);
		clinic.rejectTransition(clinic.adminBearer, id, "PAID", "Closed is terminal");
		clinic.api.assertNothingSensitiveWasReturned();
	}

	@Test
	void flowCancelABookedAndACheckedInAppointmentWithAReason() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		Catalog catalog = clinic.createCatalog("50.00", "10.00");

		long booked = clinic.book(client);
		clinic.rejectTransition(clinic.adminBearer, booked, "CANCELLED", null);
		JsonNode cancelled = clinic.forward(clinic.adminBearer, booked, "CANCELLED", "Owner called to cancel");
		assertThat(cancelled.get("cancellationReason").asString()).isEqualTo("Owner called to cancel");

		long checkedIn = clinic.book(client);
		clinic.forward(clinic.adminBearer, checkedIn, "CHECKED_IN", null);
		clinic.forward(clinic.adminBearer, checkedIn, "CANCELLED", "Owner left before the visit");

		for (long id : List.of(booked, checkedIn)) {
			clinic.rejectTransition(clinic.adminBearer, id, "BOOKED", "Undo the cancellation");
			clinic.rejectTransition(clinic.adminBearer, id, "CHECKED_IN", null);
			clinic.api.post(409, "/api/appointments/" + id + "/line-items", clinic.vetBearer,
					Map.of("serviceId", catalog.serviceId(), "quantity", 1));
			clinic.api.post(409, "/api/appointments/" + id + "/payments", clinic.adminBearer,
					Map.of("amount", 1));
			assertThat(clinic.appointment(id, clinic.adminBearer).get("status").asString()).isEqualTo("CANCELLED");
		}
		clinic.api.assertNothingSensitiveWasReturned();
	}

	@Test
	void flowLookUpHistoryBySearchAndKeepItAfterTheOwnerIsSoftDeleted() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		Catalog catalog = clinic.createCatalog("50.00", "10.00");
		long visitId = clinic.runCompleteVisit(client, catalog, false);
		StaffMember otherVet = clinic.addVet();
		long otherVetVisit = clinic.book(client, otherVet.id());

		assertThat(searchPetIds(clinic, "?q=" + client.phone())).contains(client.petId());
		assertThat(searchPetIds(clinic, "?q=" + client.chip())).containsExactly(client.petId());
		assertThat(searchPetIds(clinic, "?q=" + client.petName().toLowerCase())).contains(client.petId());
		JsonNode byName = clinic.api.get(200, "/api/search?q=NUMBER" + client.phone(), clinic.vetBearer);
		assertThat(byName.get("owners").get(0).get("id").asLong()).isEqualTo(client.ownerId());

		JsonNode history = clinic.api.get(200, "/api/pets/" + client.petId() + "/history", clinic.adminBearer);
		assertThat(ids(history)).containsExactly(otherVetVisit, visitId);
		JsonNode vetHistory = clinic.api.get(200, "/api/pets/" + client.petId() + "/history", clinic.vetBearer);
		assertThat(ids(vetHistory)).containsExactly(visitId);
		assertThat(vetHistory.get("content").get(0).get("diagnosis").asString()).isEqualTo("Sprained paw");
		assertThat(vetHistory.get("content").get(0).get("prescriptions").size()).isEqualTo(1);

		clinic.api.expect(409, HttpMethod.DELETE, "/api/owners/" + client.ownerId(), clinic.adminBearer, null);
		clinic.forward(clinic.adminBearer, otherVetVisit, "CANCELLED", "Rescheduled elsewhere");
		clinic.api.expect(204, HttpMethod.DELETE, "/api/owners/" + client.ownerId(), clinic.adminBearer, null);

		assertThat(searchPetIds(clinic, "?q=" + client.phone())).isEmpty();
		assertThat(searchPetIds(clinic, "?q=" + client.chip())).isEmpty();
		clinic.api.get(404, "/api/owners/" + client.ownerId(), clinic.adminBearer);
		JsonNode afterDelete = clinic.api.get(200, "/api/pets/" + client.petId() + "/history", clinic.adminBearer);
		assertThat(ids(afterDelete)).containsExactly(otherVetVisit, visitId);
		JsonNode appointment = clinic.appointment(visitId, clinic.vetBearer);
		assertThat(appointment.get("pet").get("name").asString()).isEqualTo(client.petName());
		assertThat(appointment.get("pet").get("ownerId").asLong()).isEqualTo(client.ownerId());
		clinic.api.assertNothingSensitiveWasReturned();
	}

	@Test
	void auditLogHoldsExactlyOneRowPerStatusChangeLineItemChangeAndPaymentOfACompleteVisit() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		Catalog catalog = clinic.createCatalog("50.00", "10.00");

		long id = clinic.runCompleteVisit(client, catalog, true);

		assertThat(clinic.expectedAudit).containsExactlyInAnyOrderEntriesOf(Map.of(
				"STATUS_CHANGE", 8, "STATUS_ROLLBACK", 1, "LINE_ITEM_ADDED", 3, "LINE_ITEM_REMOVED", 1,
				"PAYMENT_REGISTERED", 2));
		Map<String, Integer> expectedForTheVisit = new TreeMap<>(clinic.expectedAudit);
		int expectedTotal = clinic.expectedAuditTotal();
		assertThat(expectedTotal).isEqualTo(15);
		JsonNode rows = clinic.api.get(200,
				"/api/audit-logs?entityType=APPOINTMENT&entityId=" + id + "&size=100", clinic.adminBearer);
		assertThat(rows.get("page").get("totalElements").asInt()).isEqualTo(expectedTotal);
		assertThat(rows.get("content").size()).isEqualTo(expectedTotal);

		Map<String, Integer> actual = new TreeMap<>();
		List<Instant> timestamps = new ArrayList<>();
		for (JsonNode row : rows.get("content")) {
			assertThat(row.get("entityType").asString()).isEqualTo("APPOINTMENT");
			assertThat(row.get("entityId").asLong()).isEqualTo(id);
			assertThat(row.get("employeeId").isNull()).isFalse();
			assertThat(row.get("employeeUsername").asString()).isNotBlank();
			assertThat(row.get("timestamp").isNull()).isFalse();
			assertThat(row.get("oldValue").asString()).isNotBlank();
			assertThat(row.get("newValue").asString()).isNotBlank();
			timestamps.add(Instant.parse(row.get("timestamp").asString()));
			actual.merge(row.get("action").asString(), 1, Integer::sum);
		}
		assertThat(actual).isEqualTo(expectedForTheVisit);
		assertThat(timestamps).isSortedAccordingTo(Comparator.reverseOrder());

		long otherId = clinic.book(client);
		clinic.forward(clinic.adminBearer, otherId, "CANCELLED", "Duplicate booking");
		JsonNode otherRows = clinic.api.get(200,
				"/api/audit-logs?entityType=APPOINTMENT&entityId=" + otherId, clinic.adminBearer);
		assertThat(otherRows.get("page").get("totalElements").asInt()).isEqualTo(1);
		JsonNode paymentRows = clinic.api.get(200, "/api/audit-logs?entityType=APPOINTMENT&entityId=" + id
				+ "&action=PAYMENT_REGISTERED", clinic.adminBearer);
		assertThat(paymentRows.get("page").get("totalElements").asInt()).isEqualTo(2);
		for (JsonNode row : paymentRows.get("content")) {
			assertThat(row.get("employeeId").asLong()).isEqualTo(clinic.adminId);
		}
		clinic.api.get(403, "/api/audit-logs?entityType=APPOINTMENT&entityId=" + id, clinic.vetBearer);
		clinic.api.get(401, "/api/audit-logs?entityType=APPOINTMENT&entityId=" + id, null);
		clinic.api.assertNothingSensitiveWasReturned();
	}

	@Test
	void responsesNeverExposePasswordsOrHashesEvenForEmployeeEndpoints() throws Exception {
		ClinicScenario clinic = scenario();

		JsonNode employees = clinic.api.get(200, "/api/employees?size=100", clinic.adminBearer);
		JsonNode vet = clinic.api.get(200, "/api/employees/" + clinic.vetId, clinic.adminBearer);
		clinic.api.expect(200, HttpMethod.PUT, "/api/employees/" + clinic.vetId, clinic.adminBearer,
				Map.of("fullName", "Dr. Renamed", "username", vet.get("username").asString(), "role", "VET",
						"password", "AnotherPassw0rd!"));

		assertThat(employees.get("content").size()).isGreaterThan(0);
		for (JsonNode employee : employees.get("content")) {
			assertThat(employee.has("passwordHash")).isFalse();
			assertThat(employee.has("password")).isFalse();
		}
		clinic.api.assertNothingSensitiveWasReturned();
	}

	private List<Long> searchPetIds(ClinicScenario clinic, String query) throws Exception {
		JsonNode result = clinic.api.get(200, "/api/search" + query, clinic.adminBearer);
		List<Long> ids = new ArrayList<>();
		for (JsonNode pet : result.get("pets")) {
			ids.add(pet.get("id").asLong());
		}
		return ids;
	}

	private static List<Long> ids(JsonNode page) {
		List<Long> ids = new ArrayList<>();
		for (JsonNode item : page.get("content")) {
			ids.add(item.get("id").asLong());
		}
		return ids;
	}
}
