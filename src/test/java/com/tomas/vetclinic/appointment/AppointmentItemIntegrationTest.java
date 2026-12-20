package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import com.tomas.vetclinic.audit.AuditAction;
import com.tomas.vetclinic.audit.AuditLog;
import com.tomas.vetclinic.audit.AuditLogRepository;
import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.MedicationRepository;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.catalog.ServiceItemRepository;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRole;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.pet.Sex;
import com.tomas.vetclinic.pet.Species;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class AppointmentItemIntegrationTest {

	private static final AtomicLong PHONE_SEQUENCE = new AtomicLong(940_000_000L);
	private static final AtomicLong CODE_SEQUENCE = new AtomicLong();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private PetRepository petRepository;

	@Autowired
	private ServiceItemRepository serviceItemRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void totalAndBalanceAre130AfterAddingAServiceAndAMedicationInTheResponseAndOnAFreshGet() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem service = createService("50.00");
		Medication medication = createMedication("10.00");

		addServiceItem(vetBearer, id, service, 2).andExpect(status().isCreated())
				.andExpect(jsonPath("$.total").value(100.00))
				.andExpect(jsonPath("$.lineItems.length()").value(1))
				.andExpect(jsonPath("$.lineItems[0].serviceId").value(service.getId()))
				.andExpect(jsonPath("$.lineItems[0].medicationId").doesNotExist())
				.andExpect(jsonPath("$.lineItems[0].quantity").value(2))
				.andExpect(jsonPath("$.lineItems[0].unitPrice").value(50.00))
				.andExpect(jsonPath("$.lineItems[0].lineTotal").value(100.00))
				.andExpect(jsonPath("$.lineItems[0].performerId").value(vet.getId()));
		addMedicationItem(vetBearer, id, medication, 3).andExpect(status().isCreated())
				.andExpect(jsonPath("$.total").value(130.00))
				.andExpect(jsonPath("$.balance").value(130.00))
				.andExpect(jsonPath("$.lineItems.length()").value(2))
				.andExpect(jsonPath("$.lineItems[1].medicationId").value(medication.getId()))
				.andExpect(jsonPath("$.lineItems[1].unitPrice").value(10.00));

		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, vetBearer))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(130.00))
				.andExpect(jsonPath("$.balance").value(130.00))
				.andExpect(jsonPath("$.lineItems.length()").value(2));
		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(130.00));
	}

	@Test
	void unitPriceIsCopiedSoLaterPriceChangesAffectOnlyNewItems() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem service = createService("50.00");
		addServiceItem(vetBearer, id, service, 2).andExpect(status().isCreated());

		mockMvc.perform(put("/api/services/" + service.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("code", service.getCode(), "name", service.getName(),
						"durationMinutes", 10, "price", new BigDecimal("80.00")))))
				.andExpect(status().isOk()).andExpect(jsonPath("$.price").value(80.00));

		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, vetBearer))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.lineItems[0].unitPrice").value(50.00))
				.andExpect(jsonPath("$.total").value(100.00));
		addServiceItem(vetBearer, id, service, 1).andExpect(status().isCreated())
				.andExpect(jsonPath("$.lineItems[0].unitPrice").value(50.00))
				.andExpect(jsonPath("$.lineItems[1].unitPrice").value(80.00))
				.andExpect(jsonPath("$.total").value(180.00));
	}

	@Test
	void removingAnItemRecalculatesTheTotalAndEachChangeWritesExactlyOneMatchingAuditRow() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.CHECKED_IN);
		ServiceItem service = createService("50.00");
		Medication medication = createMedication("10.00");

		addServiceItem(vetBearer, id, service, 2).andExpect(status().isCreated());
		JsonNode afterSecond = body(addMedicationItem(vetBearer, id, medication, 3).andExpect(status().isCreated()));
		long medicationItemId = afterSecond.get("lineItems").get(1).get("id").asLong();
		long serviceItemId = afterSecond.get("lineItems").get(0).get("id").asLong();

		removeLineItem(vetBearer, id, medicationItemId).andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(100.00))
				.andExpect(jsonPath("$.balance").value(100.00))
				.andExpect(jsonPath("$.lineItems.length()").value(1));
		removeLineItem(vetBearer, id, serviceItemId).andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(0.00))
				.andExpect(jsonPath("$.lineItems.length()").value(0));

		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, vetBearer))
				.andExpect(jsonPath("$.total").value(0.00));
		assertThat(countRows("line_items", id)).isZero();
		List<AuditLog> rows = auditRows(id);
		assertThat(rows).hasSize(4);
		assertThat(rows).extracting(AuditLog::getAction).containsExactly(AuditAction.LINE_ITEM_ADDED,
				AuditAction.LINE_ITEM_ADDED, AuditAction.LINE_ITEM_REMOVED, AuditAction.LINE_ITEM_REMOVED);
		assertThat(rows).extracting(AuditLog::getOldValue).containsExactly("total=0.00; balance=0.00",
				"total=100.00; balance=100.00", "total=130.00; balance=130.00", "total=100.00; balance=100.00");
		assertThat(rows).extracting(AuditLog::getNewValue).containsExactly("total=100.00; balance=100.00",
				"total=130.00; balance=130.00", "total=100.00; balance=100.00", "total=0.00; balance=0.00");
		assertThat(rows).extracting(AuditLog::getEmployeeId).containsOnly(vet.getId());
		assertThat(rows).extracting(AuditLog::getTimestamp).doesNotContainNull();
		assertThat(rows).extracting(AuditLog::getEntityType).containsOnly("APPOINTMENT");
	}

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void lineItemsAndPrescriptionsAreAcceptedOnlyInCheckedInInProgressAndOnHold(AppointmentStatus status)
			throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, status);
		boolean editable = status == AppointmentStatus.CHECKED_IN || status == AppointmentStatus.IN_PROGRESS
				|| status == AppointmentStatus.ON_HOLD;
		Medication medication = createMedication("10.00");

		ResultActions lineItem = addServiceItem(vetBearer, id, createService("50.00"), 1);
		ResultActions prescription = addPrescription(vetBearer, id, medication, "1 tablet", "twice a day", 5);

		if (editable) {
			lineItem.andExpect(status().isCreated());
			prescription.andExpect(status().isCreated());
			assertThat(countRows("line_items", id)).isEqualTo(1);
			assertThat(countRows("prescriptions", id)).isEqualTo(1);
			assertThat(auditRows(id)).hasSize(1);
		}
		else {
			lineItem.andExpect(status().isConflict());
			prescription.andExpect(status().isConflict());
			assertThat(countRows("line_items", id)).isZero();
			assertThat(countRows("prescriptions", id)).isZero();
			assertThat(auditRows(id)).isEmpty();
		}
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "BOOKED", "READY", "PAID", "CLOSED", "CANCELLED" })
	void returns409WhenRemovingItemsAndPrescriptionsInANonEditableStatusAndKeepsThemWithNoAuditRow(
			AppointmentStatus status) throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		long itemId = body(addServiceItem(vetBearer, id, createService("50.00"), 1).andExpect(status().isCreated()))
				.get("lineItems").get(0).get("id").asLong();
		long prescriptionId = body(addPrescription(vetBearer, id, createMedication("10.00"), "1 tablet", "daily", 3)
				.andExpect(status().isCreated())).get("prescriptions").get(0).get("id").asLong();
		setStatus(id, status);

		removeLineItem(vetBearer, id, itemId).andExpect(status().isConflict());
		removePrescription(vetBearer, id, prescriptionId).andExpect(status().isConflict());

		assertThat(countRows("line_items", id)).isEqualTo(1);
		assertThat(countRows("prescriptions", id)).isEqualTo(1);
		assertThat(auditRows(id)).hasSize(1);
	}

	@Test
	void returns400WhenBothOrNeitherOfServiceIdAndMedicationIdAreGivenOrQuantityIsInvalid() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem service = createService("50.00");
		Medication medication = createMedication("10.00");

		postLineItem(vetBearer, id, map("serviceId", service.getId(), "medicationId", medication.getId(), "quantity", 1))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("exactlyOneTargetGiven")));
		postLineItem(vetBearer, id, map("quantity", 1)).andExpect(status().isBadRequest());
		postLineItem(vetBearer, id, map("serviceId", service.getId(), "quantity", 0))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.details[*].field", hasItem("quantity")));
		postLineItem(vetBearer, id, map("serviceId", service.getId(), "quantity", -2))
				.andExpect(status().isBadRequest());
		postLineItem(vetBearer, id, map("serviceId", service.getId())).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("quantity")));

		assertThat(countRows("line_items", id)).isZero();
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void returns400ForAnInvalidPrescriptionBody() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		Medication medication = createMedication("10.00");

		postPrescription(vetBearer, id, map("medicationId", medication.getId(), "dosage", " ", "frequency", "daily",
				"courseDays", 3)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("dosage")));
		postPrescription(vetBearer, id, map("medicationId", medication.getId(), "dosage", "1 tablet",
				"frequency", "daily", "courseDays", 0)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("courseDays")));
		postPrescription(vetBearer, id, map("dosage", "1 tablet", "frequency", "daily", "courseDays", 3))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("medicationId")));

		assertThat(countRows("prescriptions", id)).isZero();
	}

	@Test
	void returns404ForUnknownServiceMedicationAppointmentAndPerformer() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);

		postLineItem(vetBearer, id, map("serviceId", 999_999L, "quantity", 1)).andExpect(status().isNotFound());
		postLineItem(vetBearer, id, map("medicationId", 999_999L, "quantity", 1)).andExpect(status().isNotFound());
		postLineItem(vetBearer, id, map("serviceId", createService("5.00").getId(), "quantity", 1, "performerId",
				999_999L)).andExpect(status().isNotFound());
		postPrescription(vetBearer, id, map("medicationId", 999_999L, "dosage", "1", "frequency", "daily",
				"courseDays", 1)).andExpect(status().isNotFound());
		postLineItem(vetBearer, 999_999L, map("serviceId", createService("5.00").getId(), "quantity", 1))
				.andExpect(status().isNotFound());

		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void performerDefaultsToTheActingVetAndMustBeAnActiveEmployee() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		Employee colleague = testUsers.createVet();
		Employee inactive = testUsers.createEmployee(EmployeeRole.VET, false);
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem service = createService("20.00");

		postLineItem(vetBearer, id, map("serviceId", service.getId(), "quantity", 1, "performerId", colleague.getId()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.lineItems[0].performerId").value(colleague.getId()));
		postLineItem(vetBearer, id, map("serviceId", service.getId(), "quantity", 1))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.lineItems[1].performerId").value(vet.getId()));
		postLineItem(vetBearer, id, map("serviceId", service.getId(), "quantity", 1, "performerId", inactive.getId()))
				.andExpect(status().isBadRequest());

		assertThat(countRows("line_items", id)).isEqualTo(2);
		assertThat(auditRows(id)).hasSize(2);
	}

	@Test
	void returns403ForAnotherVetAndForTheAdminOnEveryItemEndpointAndLeavesNothingChanged() throws Exception {
		Employee assigned = testUsers.createVet();
		String assignedBearer = testUsers.bearer(assigned);
		long id = createAppointment(assigned, AppointmentStatus.IN_PROGRESS);
		long itemId = body(addServiceItem(assignedBearer, id, createService("50.00"), 1)).get("lineItems").get(0)
				.get("id").asLong();
		Medication medication = createMedication("10.00");
		long prescriptionId = body(addPrescription(assignedBearer, id, medication, "1 tablet", "daily", 3))
				.get("prescriptions").get(0).get("id").asLong();
		ServiceItem service = createService("5.00");

		for (String bearer : List.of(testUsers.vetBearer(), testUsers.adminBearer())) {
			addServiceItem(bearer, id, service, 1).andExpect(status().isForbidden());
			removeLineItem(bearer, id, itemId).andExpect(status().isForbidden());
			addPrescription(bearer, id, medication, "1 tablet", "daily", 3).andExpect(status().isForbidden());
			removePrescription(bearer, id, prescriptionId).andExpect(status().isForbidden());
		}

		assertThat(countRows("line_items", id)).isEqualTo(1);
		assertThat(countRows("prescriptions", id)).isEqualTo(1);
		assertThat(auditRows(id)).hasSize(1);
	}

	@Test
	void returns401WithoutToken() throws Exception {
		mockMvc.perform(post("/api/appointments/1/line-items").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/appointments/1/line-items/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/appointments/1/prescriptions").contentType(MediaType.APPLICATION_JSON)
				.content("{}")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/appointments/1/prescriptions/1")).andExpect(status().isUnauthorized());
	}

	@Test
	void returns404WhenTheItemOrPrescriptionBelongsToAnotherAppointment() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long first = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		long second = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		long itemId = body(addServiceItem(vetBearer, first, createService("50.00"), 1)).get("lineItems").get(0)
				.get("id").asLong();
		long prescriptionId = body(addPrescription(vetBearer, first, createMedication("10.00"), "1", "daily", 3))
				.get("prescriptions").get(0).get("id").asLong();

		removeLineItem(vetBearer, second, itemId).andExpect(status().isNotFound());
		removePrescription(vetBearer, second, prescriptionId).andExpect(status().isNotFound());
		removeLineItem(vetBearer, first, 999_999L).andExpect(status().isNotFound());
		removePrescription(vetBearer, first, 999_999L).andExpect(status().isNotFound());

		assertThat(countRows("line_items", first)).isEqualTo(1);
		assertThat(countRows("prescriptions", first)).isEqualTo(1);
		assertThat(auditRows(first)).hasSize(1);
		assertThat(auditRows(second)).isEmpty();
	}

	@Test
	void prescriptionIsCreatedAppearsInTheAppointmentResponseAndIsRemovedWithoutAuditRows() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.ON_HOLD);
		Medication medication = createMedication("10.00");

		JsonNode created = body(addPrescription(vetBearer, id, medication, " 1 tablet ", "twice a day", 7)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.prescriptions.length()").value(1))
				.andExpect(jsonPath("$.prescriptions[0].medicationId").value(medication.getId()))
				.andExpect(jsonPath("$.prescriptions[0].medicationName").value(medication.getName()))
				.andExpect(jsonPath("$.prescriptions[0].dosage").value("1 tablet"))
				.andExpect(jsonPath("$.prescriptions[0].frequency").value("twice a day"))
				.andExpect(jsonPath("$.prescriptions[0].courseDays").value(7))
				.andExpect(jsonPath("$.total").value(0.00)));
		long prescriptionId = created.get("prescriptions").get(0).get("id").asLong();

		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, vetBearer))
				.andExpect(jsonPath("$.prescriptions.length()").value(1));

		removePrescription(vetBearer, id, prescriptionId).andExpect(status().isOk())
				.andExpect(jsonPath("$.prescriptions.length()").value(0));
		assertThat(countRows("prescriptions", id)).isZero();
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void returns409WhenDeletingAServiceOrMedicationUsedByALineItemOrPrescription() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem usedService = createService("50.00");
		Medication usedInLineItem = createMedication("10.00");
		Medication usedInPrescription = createMedication("12.00");
		ServiceItem unusedService = createService("7.00");
		Medication unusedMedication = createMedication("3.00");
		addServiceItem(vetBearer, id, usedService, 1).andExpect(status().isCreated());
		addMedicationItem(vetBearer, id, usedInLineItem, 1).andExpect(status().isCreated());
		addPrescription(vetBearer, id, usedInPrescription, "1", "daily", 2).andExpect(status().isCreated());

		mockMvc.perform(delete("/api/services/" + usedService.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.status").value(409));
		mockMvc.perform(delete("/api/medications/" + usedInLineItem.getId())
				.header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isConflict());
		mockMvc.perform(delete("/api/medications/" + usedInPrescription.getId())
				.header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isConflict());

		mockMvc.perform(get("/api/services/" + usedService.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isOk());
		mockMvc.perform(delete("/api/services/" + unusedService.getId()).header(HttpHeaders.AUTHORIZATION,
				adminBearer)).andExpect(status().isNoContent());
		mockMvc.perform(delete("/api/medications/" + unusedMedication.getId()).header(HttpHeaders.AUTHORIZATION,
				adminBearer)).andExpect(status().isNoContent());
	}

	@Test
	void serviceAndMedicationCanBeDeletedAgainAfterTheirLineItemsAreRemoved() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem service = createService("50.00");
		long itemId = body(addServiceItem(vetBearer, id, service, 1)).get("lineItems").get(0).get("id").asLong();

		mockMvc.perform(delete("/api/services/" + service.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isConflict());
		removeLineItem(vetBearer, id, itemId).andExpect(status().isOk());

		mockMvc.perform(delete("/api/services/" + service.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isNoContent());
	}

	@Test
	void databaseRejectsALineItemWithBothOrNeitherOfServiceAndMedication() throws Exception {
		Employee vet = testUsers.createVet();
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem service = createService("50.00");
		Medication medication = createMedication("10.00");
		String sql = "insert into line_items (appointment_id, service_id, medication_id, quantity, unit_price, "
				+ "performer_id, created_at) values (?, ?, ?, 1, 1.00, ?, current_timestamp)";

		assertThatThrownBy(() -> jdbcTemplate.update(sql, id, service.getId(), medication.getId(), vet.getId()))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbcTemplate.update(sql, id, null, null, vet.getId()))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(countRows("line_items", id)).isZero();
	}

	@Test
	void concurrentAddsNeverLoseAnItemOrItsAuditRow() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem service = createService("10.00");
		int threads = 4;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		int created = 0;
		try {
			List<Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				Callable<Integer> call = () -> {
					start.await();
					return addServiceItem(vetBearer, id, service, 1).andReturn().getResponse().getStatus();
				};
				results.add(executor.submit(call));
			}
			start.countDown();
			for (Future<Integer> result : results) {
				int statusCode = result.get();
				assertThat(statusCode).isIn(201, 409);
				if (statusCode == 201) {
					created++;
				}
			}
		}
		finally {
			executor.shutdownNow();
		}

		assertThat(created).isGreaterThanOrEqualTo(1);
		assertThat(countRows("line_items", id)).isEqualTo(created);
		List<AuditLog> rows = auditRows(id);
		assertThat(rows).hasSize(created);
		assertThat(rows.get(rows.size() - 1).getNewValue()).isEqualTo(
				"total=" + new BigDecimal("10.00").multiply(BigDecimal.valueOf(created)).toPlainString() + "; balance="
						+ new BigDecimal("10.00").multiply(BigDecimal.valueOf(created)).toPlainString());
	}

	private long countRows(String table, long appointmentId) {
		Long count = jdbcTemplate.queryForObject("select count(*) from " + table + " where appointment_id = ?",
				Long.class, appointmentId);
		return count == null ? 0 : count;
	}

	/** The audit rows of the appointment, oldest first. */
	private List<AuditLog> auditRows(long id) {
		List<AuditLog> rows = new ArrayList<>(auditLogRepository
				.search("APPOINTMENT", id, null, null, (Instant) null, (Instant) null, PageRequest.of(0, 100))
				.getContent());
		Collections.reverse(rows);
		return rows;
	}

	private void setStatus(long appointmentId, AppointmentStatus status) {
		jdbcTemplate.update("update appointments set status = ? where id = ?", status.name(), appointmentId);
	}

	private ServiceItem createService(String price) {
		return serviceItemRepository.save(new ServiceItem("INC12-S" + CODE_SEQUENCE.incrementAndGet(), "Service",
				10, new BigDecimal(price)));
	}

	private Medication createMedication(String salePrice) {
		return medicationRepository.save(new Medication("INC12-M" + CODE_SEQUENCE.incrementAndGet(), "Medication",
				"tablet", new BigDecimal("1.00"), new BigDecimal(salePrice)));
	}

	private long createAppointment(Employee vet, AppointmentStatus status) throws Exception {
		Owner owner = ownerRepository.save(new Owner("Owner", "+" + PHONE_SEQUENCE.incrementAndGet(), null));
		Pet pet = new Pet(owner);
		pet.update("Rex", Species.DOG, null, Sex.UNKNOWN, null, null, null, null);
		petRepository.save(pet);
		Map<String, Object> body = Map.of("petId", pet.getId(), "vetId", vet.getId(),
				"dateTime", LocalDateTime.of(2034, 2, 3, 9, 0).toString(), "complaint", "Check-up");
		String response = mockMvc.perform(post("/api/appointments")
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(body))).andExpect(status().isCreated()).andReturn()
				.getResponse().getContentAsString();
		long id = objectMapper.readTree(response).get("id").asLong();
		setStatus(id, status);
		return id;
	}

	private ResultActions addServiceItem(String bearer, long id, ServiceItem service, int quantity)
			throws Exception {
		return postLineItem(bearer, id, map("serviceId", service.getId(), "quantity", quantity));
	}

	private ResultActions addMedicationItem(String bearer, long id, Medication medication, int quantity)
			throws Exception {
		return postLineItem(bearer, id, map("medicationId", medication.getId(), "quantity", quantity));
	}

	private ResultActions postLineItem(String bearer, long id, Map<String, Object> body) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/line-items")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(body)));
	}

	private ResultActions removeLineItem(String bearer, long id, long itemId) throws Exception {
		return mockMvc.perform(delete("/api/appointments/" + id + "/line-items/" + itemId)
				.header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private ResultActions addPrescription(String bearer, long id, Medication medication, String dosage,
			String frequency, int courseDays) throws Exception {
		return postPrescription(bearer, id, map("medicationId", medication.getId(), "dosage", dosage, "frequency",
				frequency, "courseDays", courseDays));
	}

	private ResultActions postPrescription(String bearer, long id, Map<String, Object> body) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/prescriptions")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(body)));
	}

	private ResultActions removePrescription(String bearer, long id, long prescriptionId) throws Exception {
		return mockMvc.perform(delete("/api/appointments/" + id + "/prescriptions/" + prescriptionId)
				.header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private JsonNode body(ResultActions actions) throws Exception {
		return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
	}

	private static Map<String, Object> map(Object... keysAndValues) {
		Map<String, Object> map = new HashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			map.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		return map;
	}
}
