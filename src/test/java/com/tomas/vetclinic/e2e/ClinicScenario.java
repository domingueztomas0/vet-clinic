package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.support.ApiClient;
import com.tomas.vetclinic.support.TestUsers;

import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Drives the clinic through real HTTP calls: every token comes from {@code /api/auth/login} and every state change is
 * made through the public endpoints. It also counts the audit entries each accepted call is expected to write, so a
 * test can compare the count with the audit log afterwards.
 */
final class ClinicScenario {

	private static final AtomicLong SEQUENCE = new AtomicLong(980_000_000L);

	final ApiClient api;
	final String adminBearer;
	final long adminId;
	final String vetBearer;
	final long vetId;

	/** Number of audit entries expected per audit action, counted from the accepted calls only. */
	final Map<String, Integer> expectedAudit = new TreeMap<>();

	private ClinicScenario(ApiClient api, String adminBearer, long adminId, String vetBearer, long vetId) {
		this.api = api;
		this.adminBearer = adminBearer;
		this.adminId = adminId;
		this.vetBearer = vetBearer;
		this.vetId = vetId;
	}

	record Client(long ownerId, String ownerName, String phone, long petId, String petName, String chip) {
	}

	record Catalog(long serviceId, long medicationId) {
	}

	record StaffMember(long id, String bearer) {
	}

	/** Logs in a seeded ADMIN, then lets that ADMIN create a VET through the API and logs the VET in. */
	static ClinicScenario start(MockMvc mockMvc, ObjectMapper objectMapper, TestUsers testUsers) throws Exception {
		ApiClient api = new ApiClient(mockMvc, objectMapper);
		Employee admin = testUsers.createAdmin();
		String adminBearer = api.login(admin.getUsername(), TestUsers.PASSWORD);
		StaffMember vet = createVet(api, adminBearer);
		return new ClinicScenario(api, adminBearer, admin.getId(), vet.bearer(), vet.id());
	}

	static StaffMember createVet(ApiClient api, String adminBearer) throws Exception {
		String username = "vet-" + UUID.randomUUID().toString().substring(0, 8);
		JsonNode created = api.post(201, "/api/employees", adminBearer, Map.of("fullName", "Dr. " + username,
				"username", username, "password", TestUsers.PASSWORD, "role", "VET", "specialization", "Surgeon"));
		return new StaffMember(created.get("id").asLong(), api.login(username, TestUsers.PASSWORD));
	}

	StaffMember addVet() throws Exception {
		return createVet(api, adminBearer);
	}

	/** Flow 1: the ADMIN registers an owner and one pet. */
	Client registerClient() throws Exception {
		long n = SEQUENCE.incrementAndGet();
		String name = "Client Number" + n;
		String phone = String.valueOf(n);
		JsonNode owner = api.post(201, "/api/owners", adminBearer,
				Map.of("fullName", name, "phone", phone, "email", "client" + n + "@example.com"));
		long ownerId = owner.get("id").asLong();
		String petName = "Pet" + n;
		String chip = "E2E-CHIP-" + n;
		JsonNode pet = api.post(201, "/api/owners/" + ownerId + "/pets", adminBearer,
				Map.of("name", petName, "species", "DOG", "breed", "Beagle", "chipNumber", chip));
		return new Client(ownerId, name, phone, pet.get("id").asLong(), petName, chip);
	}

	Catalog createCatalog(String servicePrice, String medicationSalePrice) throws Exception {
		long n = SEQUENCE.incrementAndGet();
		JsonNode service = api.post(201, "/api/services", adminBearer, Map.of("code", "E2E-SVC-" + n,
				"name", "Consultation " + n, "durationMinutes", 30, "price", new BigDecimal(servicePrice)));
		JsonNode medication = api.post(201, "/api/medications", adminBearer, Map.of("sku", "E2E-MED-" + n,
				"name", "Medication " + n, "dosageForm", "tablet", "purchasePrice", new BigDecimal("2.00"),
				"salePrice", new BigDecimal(medicationSalePrice)));
		return new Catalog(service.get("id").asLong(), medication.get("id").asLong());
	}

	/** Flow 2: the ADMIN books a visit for the pet with this scenario's vet. */
	long book(Client client) throws Exception {
		return book(client, vetId);
	}

	long book(Client client, long assignedVetId) throws Exception {
		JsonNode appointment = api.post(201, "/api/appointments", adminBearer, Map.of("petId", client.petId(),
				"vetId", assignedVetId, "dateTime", "2033-03-01T10:00:00", "complaint", "Limping on the left paw"));
		assertThat(appointment.get("status").asString()).isEqualTo("BOOKED");
		return appointment.get("id").asLong();
	}

	/** An accepted transition (HTTP 200) that writes one audit entry of the given action. */
	JsonNode transition(String bearer, long appointmentId, String target, String reason, String auditAction)
			throws Exception {
		JsonNode response = api.post(200, "/api/appointments/" + appointmentId + "/transitions", bearer,
				transitionBody(target, reason));
		assertThat(response.get("status").asString()).isEqualTo(target);
		expectAudit(auditAction);
		return response;
	}

	JsonNode forward(String bearer, long appointmentId, String target, String reason) throws Exception {
		return transition(bearer, appointmentId, target, reason, "STATUS_CHANGE");
	}

	/** A rejected transition: HTTP 409, no audit entry is expected. */
	void rejectTransition(String bearer, long appointmentId, String target, String reason) throws Exception {
		api.post(409, "/api/appointments/" + appointmentId + "/transitions", bearer, transitionBody(target, reason));
	}

	JsonNode addServiceLine(long appointmentId, long serviceId, int quantity) throws Exception {
		JsonNode response = api.post(201, "/api/appointments/" + appointmentId + "/line-items", vetBearer,
				Map.of("serviceId", serviceId, "quantity", quantity));
		expectAudit("LINE_ITEM_ADDED");
		return response;
	}

	JsonNode addMedicationLine(long appointmentId, long medicationId, int quantity) throws Exception {
		JsonNode response = api.post(201, "/api/appointments/" + appointmentId + "/line-items", vetBearer,
				Map.of("medicationId", medicationId, "quantity", quantity));
		expectAudit("LINE_ITEM_ADDED");
		return response;
	}

	JsonNode removeLineItem(long appointmentId, long itemId) throws Exception {
		JsonNode response = api.expect(200, HttpMethod.DELETE,
				"/api/appointments/" + appointmentId + "/line-items/" + itemId, vetBearer, null);
		expectAudit("LINE_ITEM_REMOVED");
		return response;
	}

	JsonNode addPrescription(long appointmentId, long medicationId) throws Exception {
		return api.post(201, "/api/appointments/" + appointmentId + "/prescriptions", vetBearer,
				Map.of("medicationId", medicationId, "dosage", "1 tablet", "frequency", "twice a day", "courseDays", 7));
	}

	JsonNode pay(long appointmentId, String amount) throws Exception {
		JsonNode response = api.post(201, "/api/appointments/" + appointmentId + "/payments", adminBearer,
				Map.of("amount", new BigDecimal(amount)));
		expectAudit("PAYMENT_REGISTERED");
		return response;
	}

	void writeClinicalNotes(long appointmentId) throws Exception {
		api.expect(200, HttpMethod.PATCH, "/api/appointments/" + appointmentId + "/clinical-notes", vetBearer,
				Map.of("anamnesis", "Limping for three days", "diagnosis", "Sprained paw",
						"examinationNotes", "Swelling on the left front paw"));
	}

	JsonNode appointment(long appointmentId, String bearer) throws Exception {
		return api.get(200, "/api/appointments/" + appointmentId, bearer);
	}

	/**
	 * Flows 3 and 4: ADMIN checks in, the VET runs the visit (with an ON_HOLD pause, one removed line item and a
	 * prescription), marks it READY, and the ADMIN registers payments until PAID and CLOSED. With {@code rollback}
	 * the ADMIN also rolls PAID back to READY and pays again. The catalog must hold a service of 50.00 and a
	 * medication of 10.00, so the total is 130.00.
	 */
	long runCompleteVisit(Client client, Catalog catalog, boolean rollback) throws Exception {
		long id = book(client);
		forward(adminBearer, id, "CHECKED_IN", null);
		forward(vetBearer, id, "IN_PROGRESS", null);
		writeClinicalNotes(id);
		addServiceLine(id, catalog.serviceId(), 2);
		addMedicationLine(id, catalog.medicationId(), 3);
		JsonNode withExtra = addServiceLine(id, catalog.serviceId(), 1);
		long extraItemId = withExtra.get("lineItems").get(2).get("id").asLong();
		assertThat(withExtra.get("total").decimalValue()).isEqualByComparingTo("180.00");
		JsonNode afterRemoval = removeLineItem(id, extraItemId);
		assertThat(afterRemoval.get("total").decimalValue()).isEqualByComparingTo("130.00");
		forward(vetBearer, id, "ON_HOLD", "Waiting for blood test results");
		addPrescription(id, catalog.medicationId());
		forward(vetBearer, id, "IN_PROGRESS", null);
		JsonNode ready = forward(vetBearer, id, "READY", null);
		assertThat(ready.get("total").decimalValue()).isEqualByComparingTo("130.00");
		assertThat(ready.get("balance").decimalValue()).isEqualByComparingTo("130.00");

		rejectTransition(adminBearer, id, "PAID", null);
		assertThat(appointment(id, adminBearer).get("status").asString()).isEqualTo("READY");
		assertThat(pay(id, "100.00").get("balance").decimalValue()).isEqualByComparingTo("30.00");
		api.post(409, "/api/appointments/" + id + "/payments", adminBearer, Map.of("amount", new BigDecimal("30.01")));
		rejectTransition(adminBearer, id, "PAID", null);
		assertThat(pay(id, "30.00").get("balance").decimalValue()).isEqualByComparingTo("0.00");

		forward(adminBearer, id, "PAID", null);
		if (rollback) {
			JsonNode rolledBack = transition(adminBearer, id, "READY", "Payment was registered by mistake",
					"STATUS_ROLLBACK");
			assertThat(rolledBack.get("payments").size()).isEqualTo(2);
			assertThat(rolledBack.get("balance").decimalValue()).isEqualByComparingTo("0.00");
			forward(adminBearer, id, "PAID", null);
		}
		JsonNode closed = forward(adminBearer, id, "CLOSED", null);
		assertThat(closed.get("balance").decimalValue()).isEqualByComparingTo("0.00");
		return id;
	}

	int expectedAuditTotal() {
		return expectedAudit.values().stream().mapToInt(Integer::intValue).sum();
	}

	private void expectAudit(String action) {
		expectedAudit.merge(action, 1, Integer::sum);
	}

	private static Map<String, Object> transitionBody(String target, String reason) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("targetStatus", target);
		if (reason != null) {
			body.put("reason", reason);
		}
		return body;
	}
}
