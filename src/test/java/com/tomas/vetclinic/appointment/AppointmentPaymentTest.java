package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.jayway.jsonpath.JsonPath;
import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.MedicationRepository;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.catalog.ServiceItemRepository;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.pet.Species;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Integration tests of the payment endpoints: the balance arithmetic, the exact audit strings, the checks and their
 * order, the access rules, the zero-balance guard of READY to PAID, the negative balance after a rollback, and the
 * invariant that total and balance always equal values computed from the rows. The concurrency and atomicity tests
 * need spies and live in {@link AppointmentTransitionHooksTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AppointmentPaymentTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private PetRepository petRepository;

	@Autowired
	private AppointmentRepository appointmentRepository;

	@Autowired
	private ServiceItemRepository serviceItemRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private Employee admin;

	private Employee vet;

	private Pet pet;

	private Appointment seed(AppointmentStatus status) {
		admin = testUsers.createAdmin();
		vet = testUsers.createVet();
		Owner owner = ownerRepository.save(new Owner("Payment Owner",
				"+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L), null));
		pet = petRepository.save(new Pet(owner, "Payment Pet", Species.DOG));
		Appointment appointment = new Appointment(LocalDateTime.of(2030, 6, 1, 9, 0), pet, vet, admin, "Checkup");
		appointment.setDiagnosis("Ear infection");
		appointment.setStatus(status);
		return appointmentRepository.save(appointment);
	}

	private ServiceItem service(String price) {
		String code = "PAY-" + UUID.randomUUID();
		return serviceItemRepository.save(new ServiceItem(code, "Service " + code, 30, new BigDecimal(price)));
	}

	private Medication medication(String salePrice) {
		String sku = "PAYMED-" + UUID.randomUUID();
		return medicationRepository.save(
				new Medication(sku, "Medication " + sku, "tablet", new BigDecimal("1.00"), new BigDecimal(salePrice)));
	}

	private String adminToken() {
		return testUsers.bearer(admin);
	}

	private String vetToken() {
		return testUsers.bearer(vet);
	}

	private ResultActions addService(Long id, String price, int quantity) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/line-items")
				.header(HttpHeaders.AUTHORIZATION, vetToken()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"serviceId\":" + service(price).getId() + ",\"quantity\":" + quantity + "}"))
				.andExpect(status().isCreated());
	}

	private ResultActions addMedication(Long id, String price, int quantity) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/line-items")
				.header(HttpHeaders.AUTHORIZATION, vetToken()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"medicationId\":" + medication(price).getId() + ",\"quantity\":" + quantity + "}"))
				.andExpect(status().isCreated());
	}

	private ResultActions removeLineItem(Long id, long itemId) throws Exception {
		return mockMvc.perform(delete("/api/appointments/" + id + "/line-items/" + itemId)
				.header(HttpHeaders.AUTHORIZATION, vetToken())).andExpect(status().isOk());
	}

	private ResultActions transition(String bearer, Long id, AppointmentStatus target, String reason)
			throws Exception {
		String body = reason == null ? "{\"targetStatus\":\"" + target + "\"}"
				: "{\"targetStatus\":\"" + target + "\",\"reason\":\"" + reason + "\"}";
		return mockMvc.perform(post("/api/appointments/" + id + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions pay(String bearer, Long id, String amount) throws Exception {
		return payRaw(bearer, id, "{\"amount\":" + amount + "}");
	}

	private ResultActions payRaw(String bearer, Long id, String body) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/payments").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions getAppointment(String bearer, Long id) throws Exception {
		return mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	/** An IN_PROGRESS appointment with a diagnosis and one service line item of the given price, moved to READY. */
	private Long readyWithTotal(String price) throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		addService(id, price, 1);
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());
		return id;
	}

	/** The READY appointment of the acceptance example: 50.00 x 2 plus 10.00 x 3 = 130.00. */
	private Long readyWith130() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		addService(id, "50.00", 2);
		addMedication(id, "10.00", 3);
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());
		return id;
	}

	private long versionOf(Long id) {
		return jdbcTemplate.queryForObject("select version from appointments where id = ?", Long.class, id);
	}

	private long paymentCount(Long id) {
		return jdbcTemplate.queryForObject("select count(*) from payments where appointment_id = ?", Long.class, id);
	}

	private String statusOf(Long id) {
		return jdbcTemplate.queryForObject("select status from appointments where id = ?", String.class, id);
	}

	private List<Map<String, Object>> paymentAuditRows(Long id) {
		return jdbcTemplate.queryForList("select action, entity_type, entity_id, old_value, new_value, employee_id "
				+ "from audit_logs where entity_type = 'APPOINTMENT' and entity_id = ? "
				+ "and action = 'PAYMENT_REGISTERED' order by id", id);
	}

	private long auditCount(Long id) {
		return jdbcTemplate.queryForObject(
				"select count(*) from audit_logs where entity_type = 'APPOINTMENT' and entity_id = ?", Long.class, id);
	}

	private long itemIdOf(ResultActions result, int index) throws Exception {
		return ((Number) JsonPath.read(bodyOf(result), "$.lineItems[" + index + "].id")).longValue();
	}

	private String bodyOf(ResultActions result) throws Exception {
		return result.andReturn().getResponse().getContentAsString();
	}

	@Test
	void paymentsReduceTheBalanceAndAnExcessIsRejectedUntilTheBalanceIsZero() throws Exception {
		Long id = readyWith130();

		pay(adminToken(), id, "100.00").andExpect(status().isCreated())
				.andExpect(content().string(containsString("\"total\":130.00")))
				.andExpect(content().string(containsString("\"balance\":30.00")))
				.andExpect(jsonPath("$.payments.length()").value(1))
				.andExpect(jsonPath("$.payments[0].amount").value(100.0));
		pay(adminToken(), id, "30.01").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Payment of 30.01 exceeds the outstanding balance 30.00"));
		assertThat(paymentCount(id)).isEqualTo(1L);
		pay(adminToken(), id, "30.00").andExpect(status().isCreated())
				.andExpect(content().string(containsString("\"balance\":0.00")))
				.andExpect(jsonPath("$.payments.length()").value(2));
		pay(adminToken(), id, "0.01").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Payment of 0.01 exceeds the outstanding balance 0.00"));

		getAppointment(adminToken(), id).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"total\":130.00")))
				.andExpect(content().string(containsString("\"balance\":0.00")))
				.andExpect(jsonPath("$.payments.length()").value(2));
		assertThat(paymentCount(id)).isEqualTo(2L);
	}

	@Test
	void eachPaymentWritesExactlyOneAuditRowWithTheExactTotalsStrings() throws Exception {
		Long id = readyWith130();

		pay(adminToken(), id, "100.00").andExpect(status().isCreated());
		pay(adminToken(), id, "30.01").andExpect(status().isConflict());
		pay(adminToken(), id, "30.00").andExpect(status().isCreated());

		List<Map<String, Object>> rows = paymentAuditRows(id);
		assertThat(rows).hasSize(2);
		assertThat(rows).extracting(row -> row.get("old_value")).containsExactly("total=130.00, balance=130.00",
				"total=130.00, balance=30.00");
		assertThat(rows).extracting(row -> row.get("new_value")).containsExactly("total=130.00, balance=30.00",
				"total=130.00, balance=0.00");
		assertThat(rows).allSatisfy(row -> {
			assertThat(row.get("action")).isEqualTo("PAYMENT_REGISTERED");
			assertThat(row.get("entity_type")).isEqualTo("APPOINTMENT");
			assertThat(row.get("entity_id")).isEqualTo(id);
			assertThat(row.get("employee_id")).isEqualTo(admin.getId());
		});
	}

	@Test
	void aRejectedPaymentLeavesNoPaymentAndNoAuditRow() throws Exception {
		Long id = readyWithTotal("20.00");
		long auditBefore = auditCount(id);
		long versionBefore = versionOf(id);

		pay(adminToken(), id, "20.01").andExpect(status().isConflict());
		pay(adminToken(), id, "0").andExpect(status().isBadRequest());

		assertThat(paymentCount(id)).isZero();
		assertThat(auditCount(id)).isEqualTo(auditBefore);
		assertThat(versionOf(id)).isEqualTo(versionBefore);
	}

	@Test
	void theResponseVersionEqualsTheDatabaseVersionAfterEachPayment() throws Exception {
		Long id = readyWithTotal("90.00");

		long before = versionOf(id);
		pay(adminToken(), id, "10.00").andExpect(status().isCreated())
				.andExpect(jsonPath("$.version").value(before + 1));
		assertThat(versionOf(id)).isEqualTo(before + 1);
		pay(adminToken(), id, "20.00").andExpect(status().isCreated())
				.andExpect(jsonPath("$.version").value(before + 2));
		assertThat(versionOf(id)).isEqualTo(before + 2);
		getAppointment(adminToken(), id).andExpect(jsonPath("$.version").value(before + 2));
	}

	@Test
	void anAmountWithOneDecimalIsStoredAtScaleTwo() throws Exception {
		Long id = readyWithTotal("20.00");

		pay(adminToken(), id, "7.5").andExpect(status().isCreated())
				.andExpect(content().string(containsString("\"amount\":7.50")))
				.andExpect(content().string(containsString("\"balance\":12.50")));

		assertThat(jdbcTemplate.queryForObject("select amount from payments where appointment_id = ?",
				BigDecimal.class, id)).isEqualTo(new BigDecimal("7.50"));
		assertThat(paymentAuditRows(id)).extracting(row -> row.get("new_value"))
				.containsExactly("total=20.00, balance=12.50");
	}

	@Test
	void thePaymentDateIsTheDayOfRegistrationOnTheUtcClock() throws Exception {
		Long id = readyWithTotal("20.00");

		LocalDate before = LocalDate.now(ZoneOffset.UTC);
		pay(adminToken(), id, "5.00").andExpect(status().isCreated());
		LocalDate after = LocalDate.now(ZoneOffset.UTC);

		LocalDate stored = jdbcTemplate.queryForObject("select payment_date from payments where appointment_id = ?",
				LocalDate.class, id);
		assertThat(stored).isBetween(before, after);
		getAppointment(adminToken(), id).andExpect(jsonPath("$.payments[0].date").value(stored.toString()));
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "0.00", "-5.00", "-0.01" })
	void returns400ForAZeroOrNegativeAmount(String amount) throws Exception {
		Long id = readyWithTotal("20.00");

		pay(adminToken(), id, amount).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].field").value("amount"));

		assertThat(paymentCount(id)).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "{}", "{\"amount\":null}", "{\"amount\":\"abc\"}", "{\"amount\":1.234}",
			"{\"amount\":12345678901.00}", "" })
	void returns400ForAMissingMalformedOrTooPreciseAmount(String body) throws Exception {
		Long id = readyWithTotal("20.00");

		payRaw(adminToken(), id, body).andExpect(status().isBadRequest());

		assertThat(paymentCount(id)).isZero();
		assertThat(paymentAuditRows(id)).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = "READY", mode = EnumSource.Mode.EXCLUDE)
	void returns409AndWritesNothingWhenTheAppointmentDoesNotAcceptPayments(AppointmentStatus current) throws Exception {
		Long id = seed(current).getId();

		pay(adminToken(), id, "1.00").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("Payments cannot be registered")));

		assertThat(paymentCount(id)).isZero();
		assertThat(auditCount(id)).isZero();
		assertThat(versionOf(id)).isZero();
	}

	@Test
	void returns409ForAPaymentInProgressAndAfterPaid() throws Exception {
		Long id = readyWithTotal("20.00");
		transition(adminToken(), id, AppointmentStatus.IN_PROGRESS, "Add one more item").andExpect(status().isOk());
		pay(adminToken(), id, "5.00").andExpect(status().isConflict());
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());
		pay(adminToken(), id, "20.00").andExpect(status().isCreated());
		transition(adminToken(), id, AppointmentStatus.PAID, null).andExpect(status().isOk());

		pay(adminToken(), id, "1.00").andExpect(status().isConflict());

		assertThat(paymentCount(id)).isEqualTo(1L);
	}

	@Test
	void checksRunInTheOrderValidationNotFoundStatusThenBalance() throws Exception {
		Long notReady = seed(AppointmentStatus.IN_PROGRESS).getId();
		Long ready = readyWithTotal("10.00");

		pay(adminToken(), Long.MAX_VALUE, "-1").andExpect(status().isBadRequest());
		pay(adminToken(), Long.MAX_VALUE, "5.00").andExpect(status().isNotFound());
		pay(adminToken(), notReady, "5.00").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("Payments cannot be registered")));
		pay(adminToken(), notReady, "5000.00").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("Payments cannot be registered")));
		pay(adminToken(), ready, "5000.00").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("exceeds the outstanding balance")));
	}

	@Test
	void aVetGets403OnPostAndNothingChanges() throws Exception {
		Long id = readyWithTotal("20.00");

		pay(vetToken(), id, "5.00").andExpect(status().isForbidden());
		pay(testUsers.vetBearer(), id, "5.00").andExpect(status().isForbidden());
		mockMvc.perform(post("/api/appointments/" + id + "/payments").contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\":5.00}")).andExpect(status().isUnauthorized());

		assertThat(paymentCount(id)).isZero();
		assertThat(paymentAuditRows(id)).isEmpty();
	}

	@Test
	void anAdminAndTheAssignedVetListThePaymentsInOrderAndAnotherVetGets403() throws Exception {
		Long id = readyWithTotal("100.00");
		pay(adminToken(), id, "10.00").andExpect(status().isCreated());
		pay(adminToken(), id, "25.50").andExpect(status().isCreated());
		pay(adminToken(), id, "0.25").andExpect(status().isCreated());

		for (String bearer : List.of(adminToken(), vetToken())) {
			mockMvc.perform(get("/api/appointments/" + id + "/payments").header(HttpHeaders.AUTHORIZATION, bearer))
					.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
					.andExpect(jsonPath("$[0].amount").value(10.0)).andExpect(jsonPath("$[1].amount").value(25.5))
					.andExpect(jsonPath("$[2].amount").value(0.25))
					.andExpect(jsonPath("$[0].id").isNumber())
					.andExpect(jsonPath("$[0].date").isString());
		}
		List<Integer> ids = JsonPath.read(bodyOf(mockMvc.perform(get("/api/appointments/" + id + "/payments")
				.header(HttpHeaders.AUTHORIZATION, adminToken()))), "$[*].id");
		assertThat(ids).isSorted();

		mockMvc.perform(get("/api/appointments/" + id + "/payments").header(HttpHeaders.AUTHORIZATION,
				testUsers.vetBearer())).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/appointments/" + id + "/payments")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/appointments/" + Long.MAX_VALUE + "/payments").header(HttpHeaders.AUTHORIZATION,
				adminToken())).andExpect(status().isNotFound());
	}

	@Test
	void anAppointmentWithoutPaymentsListsAnEmptyArray() throws Exception {
		Long id = seed(AppointmentStatus.BOOKED).getId();

		mockMvc.perform(get("/api/appointments/" + id + "/payments").header(HttpHeaders.AUTHORIZATION, adminToken()))
				.andExpect(status().isOk()).andExpect(content().json("[]"));
		getAppointment(adminToken(), id).andExpect(jsonPath("$.payments.length()").value(0));
	}

	@Test
	void theAppointmentListShowsThePaymentsAndTheBalance() throws Exception {
		Long id = readyWithTotal("40.00");
		pay(adminToken(), id, "15.00").andExpect(status().isCreated());

		mockMvc.perform(get("/api/appointments").param("petId", String.valueOf(pet.getId()))
				.header(HttpHeaders.AUTHORIZATION, adminToken())).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(content().string(containsString("\"balance\":25.00")))
				.andExpect(jsonPath("$.content[0].payments.length()").value(1))
				.andExpect(jsonPath("$.content[0].payments[0].amount").value(15.0));
	}

	@Test
	void payingWithABalanceOf30Returns409AndAfterPayingInFullThePaidAndClosedTransitionsSucceed() throws Exception {
		Long id = readyWith130();
		pay(adminToken(), id, "100.00").andExpect(status().isCreated());

		transition(adminToken(), id, AppointmentStatus.PAID, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("balance")));
		assertThat(statusOf(id)).isEqualTo("READY");
		getAppointment(adminToken(), id).andExpect(jsonPath("$.status").value("READY"))
				.andExpect(content().string(containsString("\"balance\":30.00")));

		pay(adminToken(), id, "30.00").andExpect(status().isCreated());
		transition(adminToken(), id, AppointmentStatus.PAID, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID")).andExpect(content().string(containsString("\"balance\":0.00")));
		transition(adminToken(), id, AppointmentStatus.CLOSED, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CLOSED"));
		assertThat(statusOf(id)).isEqualTo("CLOSED");
	}

	@Test
	void aTotalOfZeroCanBePaidWithoutPaymentsAndRejectsEveryPayment() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());

		pay(adminToken(), id, "0.01").andExpect(status().isConflict());
		transition(adminToken(), id, AppointmentStatus.PAID, null).andExpect(status().isOk());

		assertThat(paymentCount(id)).isZero();
	}

	@Test
	void theBalanceIsNegativeAfterARollbackAndALineItemRemovalAndFurtherPaymentsAndPaidAreRejected() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		long itemId = itemIdOf(addService(id, "40.00", 1), 0);
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());
		pay(adminToken(), id, "40.00").andExpect(status().isCreated())
				.andExpect(content().string(containsString("\"balance\":0.00")));

		transition(adminToken(), id, AppointmentStatus.IN_PROGRESS, "Item billed by mistake")
				.andExpect(status().isOk());
		removeLineItem(id, itemId).andExpect(content().string(containsString("\"total\":0.00")))
				.andExpect(content().string(containsString("\"balance\":-40.00")));
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"balance\":-40.00")));

		pay(adminToken(), id, "1.00").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Payment of 1.00 exceeds the outstanding balance -40.00"));
		transition(adminToken(), id, AppointmentStatus.PAID, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("balance")));

		assertThat(statusOf(id)).isEqualTo("READY");
		assertThat(paymentCount(id)).isEqualTo(1L);
		assertThat(paymentAuditRows(id)).hasSize(1);
		getAppointment(adminToken(), id).andExpect(content().string(containsString("\"balance\":-40.00")))
				.andExpect(jsonPath("$.payments.length()").value(1));
	}

	@Test
	void raisingTheTotalAgainAfterANegativeBalanceAllowsPayingAgain() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		long itemId = itemIdOf(addService(id, "40.00", 1), 0);
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());
		pay(adminToken(), id, "40.00").andExpect(status().isCreated());
		transition(adminToken(), id, AppointmentStatus.IN_PROGRESS, "Wrong item").andExpect(status().isOk());
		removeLineItem(id, itemId);
		addService(id, "55.00", 1).andExpect(content().string(containsString("\"balance\":15.00")));
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());

		pay(adminToken(), id, "15.01").andExpect(status().isConflict());
		pay(adminToken(), id, "15.00").andExpect(status().isCreated())
				.andExpect(content().string(containsString("\"balance\":0.00")));
		transition(adminToken(), id, AppointmentStatus.PAID, null).andExpect(status().isOk());
	}

	@Test
	void anAdminRollbackFromPaidToReadyKeepsThePaymentsAndTheBalanceStaysZero() throws Exception {
		Long id = readyWithTotal("60.00");
		pay(adminToken(), id, "25.00").andExpect(status().isCreated());
		pay(adminToken(), id, "35.00").andExpect(status().isCreated());
		transition(adminToken(), id, AppointmentStatus.PAID, null).andExpect(status().isOk());

		transition(adminToken(), id, AppointmentStatus.READY, "Payment slip checked again")
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY"))
				.andExpect(jsonPath("$.payments.length()").value(2))
				.andExpect(content().string(containsString("\"balance\":0.00")));

		assertThat(paymentCount(id)).isEqualTo(2L);
		assertThat(paymentAuditRows(id)).hasSize(2);
		getAppointment(adminToken(), id).andExpect(jsonPath("$.payments[0].amount").value(25.0))
				.andExpect(jsonPath("$.payments[1].amount").value(35.0))
				.andExpect(content().string(containsString("\"balance\":0.00")));
	}

	@Test
	void totalAndBalanceAlwaysEqualTheValuesComputedFromTheRows() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();

		ResultActions step = addService(id, "12.50", 3);
		long serviceItem = itemIdOf(step, 0);
		assertConsistent(id, bodyOf(step));
		step = addMedication(id, "7.25", 2);
		assertConsistent(id, bodyOf(step));
		step = addService(id, "3.10", 1);
		long smallItem = itemIdOf(step, 2);
		assertConsistent(id, bodyOf(step));
		step = removeLineItem(id, serviceItem);
		assertConsistent(id, bodyOf(step));

		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());
		step = pay(adminToken(), id, "5.05").andExpect(status().isCreated());
		assertConsistent(id, bodyOf(step));
		step = pay(adminToken(), id, "0.01").andExpect(status().isCreated());
		assertConsistent(id, bodyOf(step));
		pay(adminToken(), id, "999.99").andExpect(status().isConflict());
		assertConsistent(id, bodyOf(getAppointment(adminToken(), id)));

		transition(adminToken(), id, AppointmentStatus.IN_PROGRESS, "More work needed").andExpect(status().isOk());
		step = addService(id, "20.00", 1);
		assertConsistent(id, bodyOf(step));
		step = removeLineItem(id, smallItem);
		assertConsistent(id, bodyOf(step));
		transition(vetToken(), id, AppointmentStatus.READY, null).andExpect(status().isOk());

		BigDecimal outstanding = new BigDecimal("14.50").add(new BigDecimal("20.00")).subtract(new BigDecimal("5.06"));
		step = pay(adminToken(), id, outstanding.toPlainString()).andExpect(status().isCreated())
				.andExpect(content().string(containsString("\"balance\":0.00")));
		assertConsistent(id, bodyOf(step));
		transition(adminToken(), id, AppointmentStatus.PAID, null).andExpect(status().isOk());
		assertConsistent(id, bodyOf(getAppointment(adminToken(), id)));
		assertThat(paymentAuditRows(id)).hasSize(3);
	}

	/** Compares the total and balance of a response with values computed from the line item and payment rows. */
	private void assertConsistent(Long id, String body) {
		BigDecimal total = jdbcTemplate.queryForObject(
				"select coalesce(sum(quantity * unit_price), 0) from line_items where appointment_id = ?",
				BigDecimal.class, id).setScale(2);
		BigDecimal paid = jdbcTemplate
				.queryForObject("select coalesce(sum(amount), 0) from payments where appointment_id = ?",
						BigDecimal.class, id)
				.setScale(2);
		BigDecimal balance = total.subtract(paid);

		assertThat(new BigDecimal(String.valueOf((Object) JsonPath.read(body, "$.total")))).isEqualByComparingTo(total);
		assertThat(new BigDecimal(String.valueOf((Object) JsonPath.read(body, "$.balance"))))
				.isEqualByComparingTo(balance);
		assertThat(body).contains("\"total\":" + total.toPlainString()).contains("\"balance\":" + balance.toPlainString());
		List<Object> payments = JsonPath.read(body, "$.payments");
		assertThat(payments).hasSize((int) paymentCount(id));
		List<Object> items = JsonPath.read(body, "$.lineItems");
		assertThat(items).hasSize(jdbcTemplate.queryForObject("select count(*) from line_items where appointment_id = ?",
				Integer.class, id));
	}

	@Test
	void theDatabaseRejectsAPaymentOfZeroOrLess() throws Exception {
		Long id = readyWithTotal("20.00");
		String sql = "insert into payments (appointment_id, amount, payment_date, created_at) "
				+ "values (?, ?, current_date, current_timestamp)";

		assertThatThrownBy(() -> jdbcTemplate.update(sql, id, new BigDecimal("0.00")))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbcTemplate.update(sql, id, new BigDecimal("-1.00")))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(jdbcTemplate.update(sql, id, new BigDecimal("1.00"))).isEqualTo(1);
	}
}
