package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
class AppointmentPaymentIntegrationTest {

	private static final AtomicLong PHONE_SEQUENCE = new AtomicLong(960_000_000L);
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

	@Autowired
	private Clock clock;

	@Test
	void paymentsReduceTheBalanceAndAnOverpaymentReturns409() throws Exception {
		Employee vet = testUsers.createVet();
		Employee admin = testUsers.createAdmin();
		String adminBearer = testUsers.bearer(admin);
		long id = createReadyAppointmentWithTotal130(vet);

		pay(adminBearer, id, "100.00").andExpect(status().isCreated())
				.andExpect(jsonPath("$.total").value(130.00))
				.andExpect(jsonPath("$.balance").value(30.00))
				.andExpect(jsonPath("$.payments.length()").value(1))
				.andExpect(jsonPath("$.payments[0].amount").value(100.00));
		pay(adminBearer, id, "30.01").andExpect(status().isConflict()).andExpect(jsonPath("$.status").value(409));
		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(jsonPath("$.balance").value(30.00));
		pay(adminBearer, id, "30.00").andExpect(status().isCreated())
				.andExpect(jsonPath("$.balance").value(0.00))
				.andExpect(jsonPath("$.payments.length()").value(2));
		pay(adminBearer, id, "0.01").andExpect(status().isConflict());

		assertThat(countRows("payments", id)).isEqualTo(2);
		List<AuditLog> rows = paymentAuditRows(id);
		assertThat(rows).hasSize(2);
		assertThat(rows).extracting(AuditLog::getAction).containsOnly(AuditAction.PAYMENT_REGISTERED);
		assertThat(rows).extracting(AuditLog::getOldValue).containsExactly("total=130.00; balance=130.00",
				"total=130.00; balance=30.00");
		assertThat(rows).extracting(AuditLog::getNewValue).containsExactly("total=130.00; balance=30.00",
				"total=130.00; balance=0.00");
		assertThat(rows).extracting(AuditLog::getEmployeeId).containsOnly(admin.getId());
		assertThat(rows).extracting(AuditLog::getTimestamp).doesNotContainNull();
		assertThat(rows).extracting(AuditLog::getEntityType).containsOnly("APPOINTMENT");
	}

	@Test
	void paymentsAreListedAndEmbeddedWithTheAmountAndTheRegistrationDateFromTheClock() throws Exception {
		Employee vet = testUsers.createVet();
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointmentWithTotal130(vet);

		LocalDate before = LocalDate.now(clock);
		pay(adminBearer, id, "40.50").andExpect(status().isCreated());
		pay(adminBearer, id, "9.50").andExpect(status().isCreated());
		LocalDate after = LocalDate.now(clock);

		for (String bearer : List.of(adminBearer, testUsers.bearer(vet))) {
			JsonNode payments = body(mockMvc.perform(get("/api/appointments/" + id + "/payments")
					.header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk())
					.andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].amount").value(40.50))
					.andExpect(jsonPath("$[1].amount").value(9.50)));
			assertThat(LocalDate.parse(payments.get(0).get("date").asString())).isBetween(before, after);
			assertThat(payments.get(0).get("id").asLong()).isLessThan(payments.get(1).get("id").asLong());
		}
		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(jsonPath("$.payments.length()").value(2))
				.andExpect(jsonPath("$.balance").value(80.00));
	}

	@Test
	void returns403ForAnotherVetOnTheListAnd404ForAnUnknownAppointment() throws Exception {
		Employee vet = testUsers.createVet();
		long id = createReadyAppointmentWithTotal130(vet);

		mockMvc.perform(get("/api/appointments/" + id + "/payments").header(HttpHeaders.AUTHORIZATION,
				testUsers.vetBearer())).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/appointments/999999/payments").header(HttpHeaders.AUTHORIZATION,
				testUsers.adminBearer())).andExpect(status().isNotFound());
		pay(testUsers.adminBearer(), 999_999L, "1.00").andExpect(status().isNotFound());
	}

	@Test
	void returns400ForAZeroNegativeMissingOrTooPreciseAmount() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointmentWithTotal130(testUsers.createVet());

		pay(adminBearer, id, "0").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("amount")));
		pay(adminBearer, id, "0.00").andExpect(status().isBadRequest());
		pay(adminBearer, id, "-5.00").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("amount")));
		pay(adminBearer, id, "10.001").andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/appointments/" + id + "/payments").header(HttpHeaders.AUTHORIZATION, adminBearer)
				.contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("amount")));

		assertThat(countRows("payments", id)).isZero();
		assertThat(paymentAuditRows(id)).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void paymentsAreAcceptedOnlyInReady(AppointmentStatus status) throws Exception {
		Employee vet = testUsers.createVet();
		long id = createReadyAppointmentWithTotal130(vet);
		setStatus(id, status);

		ResultActions result = pay(testUsers.adminBearer(), id, "10.00");

		if (status == AppointmentStatus.READY) {
			result.andExpect(status().isCreated());
			assertThat(countRows("payments", id)).isEqualTo(1);
			assertThat(paymentAuditRows(id)).hasSize(1);
		}
		else {
			result.andExpect(status().isConflict());
			assertThat(countRows("payments", id)).isZero();
			assertThat(paymentAuditRows(id)).isEmpty();
		}
	}

	@Test
	void returns403ForAnyVetOnPostAndReturns401WithoutToken() throws Exception {
		Employee vet = testUsers.createVet();
		long id = createReadyAppointmentWithTotal130(vet);

		pay(testUsers.bearer(vet), id, "10.00").andExpect(status().isForbidden());
		pay(testUsers.vetBearer(), id, "10.00").andExpect(status().isForbidden());
		mockMvc.perform(post("/api/appointments/" + id + "/payments").contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\": 10.00}")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/appointments/" + id + "/payments")).andExpect(status().isUnauthorized());

		assertThat(countRows("payments", id)).isZero();
		assertThat(paymentAuditRows(id)).isEmpty();
	}

	@Test
	void returns409WhenMovingToPaidWithARealOutstandingBalanceThenPaidAndClosedAfterPayingInFull() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointmentWithTotal130(testUsers.createVet());

		pay(adminBearer, id, "100.00").andExpect(status().isCreated());
		transition(adminBearer, id, "PAID", null).andExpect(status().isConflict());
		assertThat(statusOf(id)).isEqualTo("READY");

		pay(adminBearer, id, "30.00").andExpect(status().isCreated());
		transition(adminBearer, id, "PAID", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID")).andExpect(jsonPath("$.balance").value(0.00));
		transition(adminBearer, id, "CLOSED", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CLOSED"));
		assertThat(statusOf(id)).isEqualTo("CLOSED");
	}

	@Test
	void anAdminRollbackFromPaidToReadyKeepsThePaymentsAndTheBalanceStaysZero() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointmentWithTotal130(testUsers.createVet());
		pay(adminBearer, id, "130.00").andExpect(status().isCreated());
		transition(adminBearer, id, "PAID", null).andExpect(status().isOk());

		transition(adminBearer, id, "READY", "Wrong appointment charged").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("READY")).andExpect(jsonPath("$.balance").value(0.00))
				.andExpect(jsonPath("$.payments.length()").value(1));

		assertThat(countRows("payments", id)).isEqualTo(1);
		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(jsonPath("$.balance").value(0.00)).andExpect(jsonPath("$.payments.length()").value(1));
	}

	@Test
	void totalAndBalanceMatchValuesComputedFromTheRowsAfterAMixedSequenceOfAddsRemovesAndPayments() throws Exception {
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		ServiceItem service = createService("33.33");
		Medication medication = createMedication("7.25");

		addLineItem(vetBearer, id, map("serviceId", service.getId(), "quantity", 3)).andExpect(status().isCreated());
		JsonNode afterSecond = body(addLineItem(vetBearer, id, map("medicationId", medication.getId(), "quantity", 4))
				.andExpect(status().isCreated()));
		assertConsistent(id, afterSecond);
		long medicationItemId = afterSecond.get("lineItems").get(1).get("id").asLong();
		assertConsistent(id, body(removeLineItem(vetBearer, id, medicationItemId).andExpect(status().isOk())));
		assertConsistent(id, body(addLineItem(vetBearer, id, map("medicationId", medication.getId(), "quantity", 2))
				.andExpect(status().isCreated())));
		patchDiagnosis(vetBearer, id);
		transition(vetBearer, id, "READY", null).andExpect(status().isOk());

		assertConsistent(id, body(pay(adminBearer, id, "50.00").andExpect(status().isCreated())));
		assertConsistent(id, body(pay(adminBearer, id, "0.01").andExpect(status().isCreated())));
		pay(adminBearer, id, "9999.00").andExpect(status().isConflict());
		transition(adminBearer, id, "IN_PROGRESS", "Forgot an item").andExpect(status().isOk());
		JsonNode afterMoreItems = body(addLineItem(vetBearer, id, map("serviceId", service.getId(), "quantity", 1))
				.andExpect(status().isCreated()));
		assertConsistent(id, afterMoreItems);
		assertConsistent(id, body(removeLineItem(vetBearer, id, afterMoreItems.get("lineItems").get(1).get("id")
				.asLong()).andExpect(status().isOk())));
		transition(vetBearer, id, "READY", null).andExpect(status().isOk());
		JsonNode fresh = body(mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION,
				adminBearer)).andExpect(status().isOk()));
		assertConsistent(id, fresh);
		BigDecimal outstanding = fresh.get("balance").decimalValue();
		assertThat(outstanding.signum()).isPositive();
		assertConsistent(id, body(pay(adminBearer, id, outstanding.toPlainString()).andExpect(status().isCreated())));
		assertThat(body(mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION,
				adminBearer))).get("balance").decimalValue()).isEqualByComparingTo("0.00");
	}

	@Test
	void concurrentPaymentsOfTheWholeBalanceAcceptExactlyOneAndWriteOneAuditRow() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointmentWithTotal130(testUsers.createVet());
		int threads = 4;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		int created = 0;
		try {
			List<Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				Callable<Integer> call = () -> {
					start.await();
					return pay(adminBearer, id, "130.00").andReturn().getResponse().getStatus();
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

		assertThat(created).isEqualTo(1);
		assertThat(countRows("payments", id)).isEqualTo(1);
		assertThat(paymentAuditRows(id)).hasSize(1);
		BigDecimal paid = jdbcTemplate.queryForObject("select coalesce(sum(amount), 0) from payments where "
				+ "appointment_id = ?", BigDecimal.class, id);
		assertThat(paid).isEqualByComparingTo("130.00");
	}

	@Test
	void databaseRejectsAPaymentThatIsNotPositive() throws Exception {
		long id = createReadyAppointmentWithTotal130(testUsers.createVet());
		String sql = "insert into payments (appointment_id, amount, payment_date, created_at) "
				+ "values (?, ?, current_date, current_timestamp)";

		assertThatThrownBy(() -> jdbcTemplate.update(sql, id, new BigDecimal("0.00")))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbcTemplate.update(sql, id, new BigDecimal("-1.00")))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(countRows("payments", id)).isZero();
	}

	@Test
	void paymentsAreNeverEditedOrDeletedThroughTheApi() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointmentWithTotal130(testUsers.createVet());
		long paymentId = body(pay(adminBearer, id, "10.00").andExpect(status().isCreated())).get("payments").get(0)
				.get("id").asLong();

		mockMvc.perform(delete("/api/appointments/" + id + "/payments/" + paymentId)
				.header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().is4xxClientError());
		mockMvc.perform(patch("/api/appointments/" + id + "/payments/" + paymentId)
				.header(HttpHeaders.AUTHORIZATION, adminBearer).contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\": 1.00}")).andExpect(status().is4xxClientError());

		assertThat(countRows("payments", id)).isEqualTo(1);
	}

	/** Compares the response with the total and the balance computed independently from the stored rows. */
	private void assertConsistent(long id, JsonNode response) {
		BigDecimal total = jdbcTemplate.queryForObject(
				"select coalesce(sum(quantity * unit_price), 0) from line_items where appointment_id = ?",
				BigDecimal.class, id);
		BigDecimal paid = jdbcTemplate.queryForObject(
				"select coalesce(sum(amount), 0) from payments where appointment_id = ?", BigDecimal.class, id);
		assertThat(response.get("total").decimalValue()).isEqualByComparingTo(total);
		assertThat(response.get("balance").decimalValue()).isEqualByComparingTo(total.subtract(paid));
	}

	private long createReadyAppointmentWithTotal130(Employee vet) throws Exception {
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(vet, AppointmentStatus.IN_PROGRESS);
		addLineItem(vetBearer, id, map("serviceId", createService("50.00").getId(), "quantity", 2))
				.andExpect(status().isCreated());
		addLineItem(vetBearer, id, map("medicationId", createMedication("10.00").getId(), "quantity", 3))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.total").value(130.00));
		setStatus(id, AppointmentStatus.READY);
		return id;
	}

	private long countRows(String table, long appointmentId) {
		Long count = jdbcTemplate.queryForObject("select count(*) from " + table + " where appointment_id = ?",
				Long.class, appointmentId);
		return count == null ? 0 : count;
	}

	/** The payment audit rows of the appointment, oldest first. */
	private List<AuditLog> paymentAuditRows(long id) {
		List<AuditLog> rows = new ArrayList<>(auditLogRepository
				.search("APPOINTMENT", id, AuditAction.PAYMENT_REGISTERED, null, (Instant) null, (Instant) null,
						PageRequest.of(0, 100))
				.getContent());
		Collections.reverse(rows);
		return rows;
	}

	private void setStatus(long appointmentId, AppointmentStatus status) {
		jdbcTemplate.update("update appointments set status = ? where id = ?", status.name(), appointmentId);
	}

	private String statusOf(long id) {
		return jdbcTemplate.queryForObject("select status from appointments where id = ?", String.class, id);
	}

	private ServiceItem createService(String price) {
		return serviceItemRepository.save(new ServiceItem("INC13-S" + CODE_SEQUENCE.incrementAndGet(), "Service",
				10, new BigDecimal(price)));
	}

	private Medication createMedication(String salePrice) {
		return medicationRepository.save(new Medication("INC13-M" + CODE_SEQUENCE.incrementAndGet(), "Medication",
				"tablet", new BigDecimal("1.00"), new BigDecimal(salePrice)));
	}

	private long createAppointment(Employee vet, AppointmentStatus status) throws Exception {
		Owner owner = ownerRepository.save(new Owner("Owner", "+" + PHONE_SEQUENCE.incrementAndGet(), null));
		Pet pet = new Pet(owner);
		pet.update("Rex", Species.DOG, null, Sex.UNKNOWN, null, null, null, null);
		petRepository.save(pet);
		Map<String, Object> body = Map.of("petId", pet.getId(), "vetId", vet.getId(),
				"dateTime", LocalDateTime.of(2035, 2, 3, 9, 0).toString(), "complaint", "Check-up");
		String response = mockMvc.perform(post("/api/appointments")
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(body))).andExpect(status().isCreated()).andReturn()
				.getResponse().getContentAsString();
		long id = objectMapper.readTree(response).get("id").asLong();
		setStatus(id, status);
		return id;
	}

	private ResultActions pay(String bearer, long id, String amount) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/payments").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content("{\"amount\": " + amount + "}"));
	}

	private ResultActions addLineItem(String bearer, long id, Map<String, Object> body) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/line-items")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(body)));
	}

	private ResultActions removeLineItem(String bearer, long id, long itemId) throws Exception {
		return mockMvc.perform(delete("/api/appointments/" + id + "/line-items/" + itemId)
				.header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private void patchDiagnosis(String vetBearer, long id) throws Exception {
		mockMvc.perform(patch("/api/appointments/" + id + "/clinical-notes")
				.header(HttpHeaders.AUTHORIZATION, vetBearer).contentType(MediaType.APPLICATION_JSON)
				.content("{\"diagnosis\": \"Healthy\"}")).andExpect(status().isOk());
	}

	private ResultActions transition(String bearer, long id, String target, String reason) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("targetStatus", target);
		if (reason != null) {
			body.put("reason", reason);
		}
		return mockMvc.perform(post("/api/appointments/" + id + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(body)));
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
