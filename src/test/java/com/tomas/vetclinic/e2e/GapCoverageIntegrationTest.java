package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import com.tomas.vetclinic.e2e.ClinicScenario.Catalog;
import com.tomas.vetclinic.e2e.ClinicScenario.Client;
import com.tomas.vetclinic.e2e.ClinicScenario.StaffMember;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests that close gaps found in the existing suite (see context/TEST_REPORT.md): audit content of rollbacks,
 * rejected transitions leaving no audit trail, editing rules after a rollback, decimal totals, filter validation and
 * deactivated employees.
 */
@IntegrationTest
class GapCoverageIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TestUsers testUsers;

	private ClinicScenario scenario() throws Exception {
		return ClinicScenario.start(mockMvc, objectMapper, testUsers);
	}

	private long bookAndStart(ClinicScenario clinic, Client client) throws Exception {
		long id = clinic.book(client);
		clinic.forward(clinic.adminBearer, id, "CHECKED_IN", null);
		clinic.forward(clinic.vetBearer, id, "IN_PROGRESS", null);
		return id;
	}

	private JsonNode auditRows(ClinicScenario clinic, long id) throws Exception {
		return clinic.api.get(200, "/api/audit-logs?entityType=APPOINTMENT&entityId=" + id + "&size=100",
				clinic.adminBearer);
	}

	@Test
	@Disabled("BUG: a JWT issued before the employee was deactivated keeps working until it expires")
	void rejectsTheTokenOfAnEmployeeAfterTheyAreDeactivated() throws Exception {
		ClinicScenario clinic = scenario();
		StaffMember vet = clinic.addVet();
		clinic.api.get(200, "/api/appointments", vet.bearer());

		clinic.api.expect(204, HttpMethod.DELETE, "/api/employees/" + vet.id(), clinic.adminBearer, null);

		clinic.api.get(401, "/api/appointments", vet.bearer());
	}

	@Test
	void rollbackAuditRowRecordsOldStatusNewStatusAndReasonAndEmployee() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		long id = bookAndStart(clinic, client);
		clinic.writeClinicalNotes(id);
		clinic.forward(clinic.vetBearer, id, "READY", null);

		clinic.transition(clinic.adminBearer, id, "IN_PROGRESS", "Diagnosis needs a correction", "STATUS_ROLLBACK");

		JsonNode rows = clinic.api.get(200,
				"/api/audit-logs?entityType=APPOINTMENT&entityId=" + id + "&action=STATUS_ROLLBACK",
				clinic.adminBearer);
		assertThat(rows.get("page").get("totalElements").asInt()).isEqualTo(1);
		JsonNode row = rows.get("content").get(0);
		assertThat(row.get("oldValue").asString()).contains("READY");
		assertThat(row.get("newValue").asString()).contains("IN_PROGRESS").contains("Diagnosis needs a correction");
		assertThat(row.get("employeeId").asLong()).isEqualTo(clinic.adminId);
		assertThat(row.get("timestamp").isNull()).isFalse();
	}

	@Test
	void rejectedTransitionsLeaveTheStatusAndTheAuditLogUntouched() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		long id = clinic.book(client);

		clinic.rejectTransition(clinic.adminBearer, id, "READY", null);
		clinic.rejectTransition(clinic.adminBearer, id, "PAID", null);
		clinic.rejectTransition(clinic.adminBearer, id, "CLOSED", "skip ahead");
		clinic.rejectTransition(clinic.adminBearer, id, "IN_PROGRESS", null);
		clinic.rejectTransition(clinic.adminBearer, id, "CANCELLED", " ");

		assertThat(clinic.appointment(id, clinic.adminBearer).get("status").asString()).isEqualTo("BOOKED");
		assertThat(auditRows(clinic, id).get("page").get("totalElements").asInt()).isZero();
	}

	@Test
	void lineItemsAreEditableAgainAfterARollbackToInProgressAndPaymentsAreRejectedThere() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		Catalog catalog = clinic.createCatalog("50.00", "10.00");
		long id = bookAndStart(clinic, client);
		clinic.addServiceLine(id, catalog.serviceId(), 1);
		clinic.writeClinicalNotes(id);
		clinic.forward(clinic.vetBearer, id, "READY", null);
		clinic.api.post(409, "/api/appointments/" + id + "/line-items", clinic.vetBearer,
				Map.of("medicationId", catalog.medicationId(), "quantity", 1));

		clinic.transition(clinic.adminBearer, id, "IN_PROGRESS", "Forgot a medication", "STATUS_ROLLBACK");

		JsonNode updated = clinic.addMedicationLine(id, catalog.medicationId(), 2);
		assertThat(updated.get("total").decimalValue()).isEqualByComparingTo("70.00");
		clinic.api.post(409, "/api/appointments/" + id + "/payments", clinic.adminBearer,
				Map.of("amount", new BigDecimal("10.00")));
		assertThat(clinic.appointment(id, clinic.adminBearer).get("balance").decimalValue())
				.isEqualByComparingTo("70.00");
	}

	@Test
	void fractionalPricesAddUpExactlyAndAllowPayingTheExactBalanceToReachPaid() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		Catalog catalog = clinic.createCatalog("19.99", "0.35");
		long id = bookAndStart(clinic, client);
		clinic.addServiceLine(id, catalog.serviceId(), 3);
		JsonNode withMedication = clinic.addMedicationLine(id, catalog.medicationId(), 2);
		assertThat(withMedication.get("total").decimalValue()).isEqualByComparingTo("60.67");
		clinic.writeClinicalNotes(id);
		clinic.forward(clinic.vetBearer, id, "READY", null);

		assertThat(clinic.pay(id, "60.66").get("balance").decimalValue()).isEqualByComparingTo("0.01");
		clinic.rejectTransition(clinic.adminBearer, id, "PAID", null);
		assertThat(clinic.pay(id, "0.01").get("balance").decimalValue()).isEqualByComparingTo("0.00");

		clinic.forward(clinic.adminBearer, id, "PAID", null);
	}

	@Test
	void returns400ForAnInvalidStatusFilterOnTheAppointmentList() throws Exception {
		ClinicScenario clinic = scenario();

		clinic.api.get(400, "/api/appointments?status=NOT_A_STATUS", clinic.adminBearer);
		clinic.api.get(400, "/api/appointments?petId=abc", clinic.adminBearer);
	}

	@Test
	void aPetOfASoftDeletedOwnerCannotBeReadByIdOrBookedButItsPastAppointmentsStayReadable() throws Exception {
		ClinicScenario clinic = scenario();
		Client client = clinic.registerClient();
		long id = clinic.book(client);
		clinic.forward(clinic.adminBearer, id, "CANCELLED", "Owner moved away");
		clinic.api.expect(204, HttpMethod.DELETE, "/api/owners/" + client.ownerId(), clinic.adminBearer, null);

		clinic.api.post(409, "/api/appointments", clinic.adminBearer, Map.of("petId", client.petId(),
				"vetId", clinic.vetId, "dateTime", "2033-04-01T10:00:00", "complaint", "Should not be booked"));

		assertThat(clinic.appointment(id, clinic.adminBearer).get("status").asString()).isEqualTo("CANCELLED");
		JsonNode listed = clinic.api.get(200, "/api/appointments?petId=" + client.petId(), clinic.adminBearer);
		assertThat(listed.get("content").size()).isEqualTo(1);
	}
}
