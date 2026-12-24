package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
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
import com.tomas.vetclinic.employee.Role;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.pet.Species;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
 * Integration tests of the line item endpoints of an appointment: totals and balance, the price copy, the audit trail,
 * the version increment, the access rule, the check order and the price list delete guard through real line items.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AppointmentLineItemTest {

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
		Owner owner = ownerRepository.save(new Owner("Billing Owner",
				"+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L), null));
		pet = petRepository.save(new Pet(owner, "Billing Pet", Species.DOG));
		Appointment appointment = new Appointment(LocalDateTime.of(2030, 5, 1, 9, 0), pet, vet, admin, "Checkup");
		appointment.setStatus(status);
		return appointmentRepository.save(appointment);
	}

	private ServiceItem service(String price) {
		String code = "SVC-" + UUID.randomUUID();
		return serviceItemRepository.save(new ServiceItem(code, "Service " + code, 30, new BigDecimal(price)));
	}

	private Medication medication(String salePrice) {
		String sku = "MED-" + UUID.randomUUID();
		return medicationRepository
				.save(new Medication(sku, "Medication " + sku, "tablet", new BigDecimal("1.00"), new BigDecimal(salePrice)));
	}

	private String vetToken() {
		return testUsers.bearer(vet);
	}

	private ResultActions addLineItem(String bearer, Long appointmentId, String body) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + appointmentId + "/line-items")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions addService(Long appointmentId, ServiceItem service, int quantity) throws Exception {
		return addLineItem(vetToken(), appointmentId,
				"{\"serviceId\":" + service.getId() + ",\"quantity\":" + quantity + "}");
	}

	private ResultActions addMedication(Long appointmentId, Medication medication, int quantity) throws Exception {
		return addLineItem(vetToken(), appointmentId,
				"{\"medicationId\":" + medication.getId() + ",\"quantity\":" + quantity + "}");
	}

	private ResultActions removeLineItem(String bearer, Long appointmentId, Long itemId) throws Exception {
		return mockMvc.perform(delete("/api/appointments/" + appointmentId + "/line-items/" + itemId)
				.header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private ResultActions getAppointment(String bearer, Long appointmentId) throws Exception {
		return mockMvc.perform(get("/api/appointments/" + appointmentId).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private long itemIdOf(ResultActions result, int index) throws Exception {
		String body = result.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.lineItems[" + index + "].id")).longValue();
	}

	private long versionOf(Long id) {
		return jdbcTemplate.queryForObject("select version from appointments where id = ?", Long.class, id);
	}

	private List<Map<String, Object>> auditRows(Long id) {
		return jdbcTemplate.queryForList("select action, entity_type, entity_id, old_value, new_value, employee_id "
				+ "from audit_logs where entity_type = 'APPOINTMENT' and entity_id = ? order by id", id);
	}

	private long lineItemCount(Long appointmentId) {
		return jdbcTemplate.queryForObject("select count(*) from line_items where appointment_id = ?", Long.class,
				appointmentId);
	}

	@Test
	void addingAServiceAndAMedicationGivesTotalAndBalanceOf130() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = service("50.00");
		Medication medication = medication("10.00");

		addService(id, service, 2).andExpect(status().isCreated())
				.andExpect(jsonPath("$.total").value(100.0))
				.andExpect(jsonPath("$.lineItems.length()").value(1))
				.andExpect(jsonPath("$.lineItems[0].serviceId").value(service.getId()))
				.andExpect(jsonPath("$.lineItems[0].serviceName").value(service.getName()))
				.andExpect(jsonPath("$.lineItems[0].medicationId").doesNotExist())
				.andExpect(jsonPath("$.lineItems[0].quantity").value(2))
				.andExpect(jsonPath("$.lineItems[0].unitPrice").value(50.0))
				.andExpect(jsonPath("$.lineItems[0].lineTotal").value(100.0))
				.andExpect(jsonPath("$.lineItems[0].performerId").value(vet.getId()))
				.andExpect(jsonPath("$.lineItems[0].performerName").value(vet.getFullName()));
		addMedication(id, medication, 3).andExpect(status().isCreated())
				.andExpect(content().string(containsString("\"total\":130.00")))
				.andExpect(content().string(containsString("\"balance\":130.00")))
				.andExpect(jsonPath("$.lineItems.length()").value(2))
				.andExpect(jsonPath("$.lineItems[1].medicationId").value(medication.getId()))
				.andExpect(jsonPath("$.lineItems[1].medicationName").value(medication.getName()))
				.andExpect(jsonPath("$.lineItems[1].serviceId").doesNotExist())
				.andExpect(jsonPath("$.lineItems[1].unitPrice").value(10.0))
				.andExpect(jsonPath("$.lineItems[1].lineTotal").value(30.0));

		getAppointment(vetToken(), id).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"total\":130.00")))
				.andExpect(content().string(containsString("\"balance\":130.00")))
				.andExpect(jsonPath("$.lineItems.length()").value(2));
		getAppointment(testUsers.bearer(admin), id).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"total\":130.00")));
	}

	@Test
	void totalAndBalanceHaveScaleTwoEvenWithoutLineItems() throws Exception {
		Long id = seed(AppointmentStatus.CHECKED_IN).getId();

		getAppointment(vetToken(), id).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"total\":0.00")))
				.andExpect(content().string(containsString("\"balance\":0.00")))
				.andExpect(jsonPath("$.lineItems.length()").value(0))
				.andExpect(jsonPath("$.prescriptions.length()").value(0));
	}

	@Test
	void theListShowsTotalAndBalanceOfEachAppointment() throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);
		addService(appointment.getId(), service("12.50"), 2).andExpect(status().isCreated());

		mockMvc.perform(get("/api/appointments").param("petId", String.valueOf(pet.getId()))
				.header(HttpHeaders.AUTHORIZATION, vetToken())).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(content().string(containsString("\"total\":25.00")))
				.andExpect(content().string(containsString("\"balance\":25.00")))
				.andExpect(jsonPath("$.content[0].lineItems.length()").value(1));
	}

	@Test
	void theUnitPriceIsCopiedWhenTheItemIsAdded() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = service("50.00");
		addService(id, service, 1).andExpect(status().isCreated());

		mockMvc.perform(put("/api/services/" + service.getId())
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\":\"" + service.getCode() + "\",\"name\":\"" + service.getName()
						+ "\",\"durationMinutes\":30,\"price\":80.00}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.price").value(80.0));

		getAppointment(vetToken(), id).andExpect(status().isOk())
				.andExpect(jsonPath("$.lineItems[0].unitPrice").value(50.0))
				.andExpect(content().string(containsString("\"total\":50.00")));
		addService(id, service, 1).andExpect(status().isCreated())
				.andExpect(jsonPath("$.lineItems[0].unitPrice").value(50.0))
				.andExpect(jsonPath("$.lineItems[1].unitPrice").value(80.0))
				.andExpect(content().string(containsString("\"total\":130.00")));
	}

	@Test
	void removingAnItemRecalculatesTheTotalAndEachChangeWritesOneAuditRow() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = service("50.00");
		Medication medication = medication("10.00");

		long firstItem = itemIdOf(addService(id, service, 2), 0);
		ResultActions afterSecondAdd = addMedication(id, medication, 3);
		long secondItem = itemIdOf(afterSecondAdd, 1);
		removeLineItem(vetToken(), id, firstItem).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"total\":30.00")))
				.andExpect(content().string(containsString("\"balance\":30.00")))
				.andExpect(jsonPath("$.lineItems.length()").value(1))
				.andExpect(jsonPath("$.lineItems[0].id").value(secondItem));
		getAppointment(vetToken(), id).andExpect(content().string(containsString("\"total\":30.00")));
		removeLineItem(vetToken(), id, secondItem).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"total\":0.00")))
				.andExpect(jsonPath("$.lineItems.length()").value(0));

		List<Map<String, Object>> rows = auditRows(id);
		assertThat(rows).hasSize(4);
		assertThat(rows).extracting(row -> row.get("action")).containsExactly("LINE_ITEM_ADDED", "LINE_ITEM_ADDED",
				"LINE_ITEM_REMOVED", "LINE_ITEM_REMOVED");
		assertThat(rows).extracting(row -> row.get("old_value")).containsExactly("total=0.00, balance=0.00",
				"total=100.00, balance=100.00", "total=130.00, balance=130.00", "total=30.00, balance=30.00");
		assertThat(rows).extracting(row -> row.get("new_value")).containsExactly("total=100.00, balance=100.00",
				"total=130.00, balance=130.00", "total=30.00, balance=30.00", "total=0.00, balance=0.00");
		assertThat(rows).allSatisfy(row -> {
			assertThat(row.get("entity_type")).isEqualTo("APPOINTMENT");
			assertThat(row.get("entity_id")).isEqualTo(id);
			assertThat(row.get("employee_id")).isEqualTo(vet.getId());
		});
	}

	@Test
	void theVersionInTheResponseIncreasesAfterEachAddAndRemove() throws Exception {
		Long id = seed(AppointmentStatus.CHECKED_IN).getId();
		ServiceItem service = service("20.00");

		ResultActions first = addService(id, service, 1).andExpect(status().isCreated())
				.andExpect(jsonPath("$.version").value(1));
		assertThat(versionOf(id)).isEqualTo(1L);
		ResultActions second = addService(id, service, 1).andExpect(jsonPath("$.version").value(2));
		assertThat(versionOf(id)).isEqualTo(2L);
		removeLineItem(vetToken(), id, itemIdOf(first, 0)).andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(3));
		assertThat(versionOf(id)).isEqualTo(3L);
		removeLineItem(vetToken(), id, itemIdOf(second, 1)).andExpect(jsonPath("$.version").value(4));
		assertThat(versionOf(id)).isEqualTo(4L);
	}

	@Test
	void payingWithARealLineItemReturns409AndKeepsTheStatus() throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);
		appointment.setDiagnosis("Ear infection");
		appointmentRepository.save(appointment);
		Long id = appointment.getId();
		addService(id, service("40.00"), 1).andExpect(status().isCreated());

		mockMvc.perform(post("/api/appointments/" + id + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, vetToken()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"targetStatus\":\"READY\"}")).andExpect(status().isOk());
		mockMvc.perform(post("/api/appointments/" + id + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, testUsers.bearer(admin)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"targetStatus\":\"PAID\"}")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("balance")));

		getAppointment(vetToken(), id).andExpect(jsonPath("$.status").value("READY"))
				.andExpect(content().string(containsString("\"balance\":40.00")));
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class,
			names = { "BOOKED", "READY", "PAID", "CLOSED", "CANCELLED" })
	void returns409AndNoAuditRowWhenTheAppointmentIsNotEditable(AppointmentStatus current) throws Exception {
		Long id = seed(current).getId();

		addService(id, service("10.00"), 1).andExpect(status().isConflict());

		assertThat(auditRows(id)).isEmpty();
		assertThat(lineItemCount(id)).isZero();
		assertThat(versionOf(id)).isZero();
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "CHECKED_IN", "IN_PROGRESS", "ON_HOLD" })
	void addsAndRemovesWhileTheAppointmentIsEditable(AppointmentStatus current) throws Exception {
		Long id = seed(current).getId();

		ResultActions added = addMedication(id, medication("4.00"), 2).andExpect(status().isCreated());
		removeLineItem(vetToken(), id, itemIdOf(added, 0)).andExpect(status().isOk());

		assertThat(auditRows(id)).hasSize(2);
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "BOOKED", "READY", "PAID", "CLOSED", "CANCELLED" })
	void removingAnItemIsRejectedWith409WhenTheAppointmentIsNotEditable(AppointmentStatus current) throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);
		Long id = appointment.getId();
		long itemId = itemIdOf(addService(id, service("10.00"), 1), 0);
		appointment = appointmentRepository.findById(id).orElseThrow();
		appointment.setStatus(current);
		appointmentRepository.save(appointment);

		removeLineItem(vetToken(), id, itemId).andExpect(status().isConflict());

		assertThat(lineItemCount(id)).isEqualTo(1L);
		assertThat(auditRows(id)).hasSize(1);
	}

	@Test
	void returns400WhenBothOrNeitherOfServiceIdAndMedicationIdAreGiven() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = service("10.00");
		Medication medication = medication("10.00");

		addLineItem(vetToken(), id, "{\"serviceId\":" + service.getId() + ",\"medicationId\":" + medication.getId()
				+ ",\"quantity\":1}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].message").value(containsString("exactly one")));
		addLineItem(vetToken(), id, "{\"quantity\":1}").andExpect(status().isBadRequest());

		assertThat(lineItemCount(id)).isZero();
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void returns400ForAQuantityOfZeroOrNoQuantity() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = service("10.00");

		addLineItem(vetToken(), id, "{\"serviceId\":" + service.getId() + ",\"quantity\":0}")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.details[0].field").value("quantity"));
		addLineItem(vetToken(), id, "{\"serviceId\":" + service.getId() + ",\"quantity\":-3}")
				.andExpect(status().isBadRequest());
		addLineItem(vetToken(), id, "{\"serviceId\":" + service.getId() + "}").andExpect(status().isBadRequest());

		assertThat(lineItemCount(id)).isZero();
	}

	@Test
	void anotherVetAndAnAdminGet403AndNothingChanges() throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);
		Long id = appointment.getId();
		ServiceItem service = service("10.00");
		long itemId = itemIdOf(addService(id, service, 1), 0);
		String body = "{\"serviceId\":" + service.getId() + ",\"quantity\":1}";

		addLineItem(testUsers.vetBearer(), id, body).andExpect(status().isForbidden());
		addLineItem(testUsers.bearer(admin), id, body).andExpect(status().isForbidden());
		removeLineItem(testUsers.vetBearer(), id, itemId).andExpect(status().isForbidden());
		removeLineItem(testUsers.bearer(admin), id, itemId).andExpect(status().isForbidden());

		assertThat(lineItemCount(id)).isEqualTo(1L);
		assertThat(auditRows(id)).hasSize(1);
		mockMvc.perform(post("/api/appointments/" + id + "/line-items").contentType(MediaType.APPLICATION_JSON)
				.content(body)).andExpect(status().isUnauthorized());
	}

	@Test
	void returns404ForAnUnknownAppointmentServiceMedicationOrItem() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();

		addService(Long.MAX_VALUE, service("10.00"), 1).andExpect(status().isNotFound());
		addLineItem(vetToken(), id, "{\"serviceId\":" + Long.MAX_VALUE + ",\"quantity\":1}")
				.andExpect(status().isNotFound());
		addLineItem(vetToken(), id, "{\"medicationId\":" + Long.MAX_VALUE + ",\"quantity\":1}")
				.andExpect(status().isNotFound());
		removeLineItem(vetToken(), id, Long.MAX_VALUE).andExpect(status().isNotFound());

		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void anItemOfAnotherAppointmentReturns404AndIsNotRemoved() throws Exception {
		Long first = seed(AppointmentStatus.IN_PROGRESS).getId();
		Employee firstVet = vet;
		long itemId = itemIdOf(addLineItem(testUsers.bearer(firstVet), first,
				"{\"serviceId\":" + service("10.00").getId() + ",\"quantity\":1}"), 0);
		Long second = seed(AppointmentStatus.IN_PROGRESS).getId();

		removeLineItem(vetToken(), second, itemId).andExpect(status().isNotFound());

		assertThat(lineItemCount(first)).isEqualTo(1L);
		assertThat(auditRows(second)).isEmpty();
	}

	@Test
	void checksRunInTheOrderValidationNotFoundForbiddenConflictThenLookups() throws Exception {
		Long id = seed(AppointmentStatus.READY).getId();
		String unknownService = "{\"serviceId\":" + Long.MAX_VALUE + ",\"quantity\":1}";

		addLineItem(vetToken(), Long.MAX_VALUE, "{\"quantity\":0}").andExpect(status().isBadRequest());
		addLineItem(vetToken(), Long.MAX_VALUE, unknownService).andExpect(status().isNotFound());
		addLineItem(testUsers.vetBearer(), id, unknownService).andExpect(status().isForbidden());
		addLineItem(vetToken(), id, unknownService).andExpect(status().isConflict());
	}

	@Test
	void thePerformerDefaultsToTheActingVetAndMayBeAnotherActiveEmployee() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = service("10.00");
		Employee assistant = testUsers.createVet();

		addLineItem(vetToken(), id, "{\"serviceId\":" + service.getId() + ",\"quantity\":1,\"performerId\":"
				+ assistant.getId() + "}").andExpect(status().isCreated())
				.andExpect(jsonPath("$.lineItems[0].performerId").value(assistant.getId()));
		addService(id, service, 1).andExpect(jsonPath("$.lineItems[1].performerId").value(vet.getId()));
	}

	@Test
	void returns400ForAnUnknownOrInactivePerformer() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = service("10.00");
		Employee inactive = testUsers.create(Role.VET, false);

		addLineItem(vetToken(), id, "{\"serviceId\":" + service.getId() + ",\"quantity\":1,\"performerId\":"
				+ Long.MAX_VALUE + "}").andExpect(status().isBadRequest());
		addLineItem(vetToken(), id, "{\"serviceId\":" + service.getId() + ",\"quantity\":1,\"performerId\":"
				+ inactive.getId() + "}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(containsString("not active")));

		assertThat(lineItemCount(id)).isZero();
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void theDatabaseRejectsALineItemWithBothOrNeitherOfServiceAndMedication() {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		Long serviceId = service("10.00").getId();
		Long medicationId = medication("10.00").getId();
		String sql = "insert into line_items (appointment_id, service_id, medication_id, quantity, unit_price, "
				+ "performer_id, created_at) values (?, ?, ?, 1, 10.00, ?, current_timestamp)";

		assertThatThrownBy(() -> jdbcTemplate.update(sql, id, null, null, vet.getId()))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbcTemplate.update(sql, id, serviceId, medicationId, vet.getId()))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(jdbcTemplate.update(sql, id, serviceId, null, vet.getId())).isEqualTo(1);
	}

	@Test
	void aServiceUsedByALineItemCannotBeDeletedUntilTheItemIsRemoved() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = service("10.00");
		long itemId = itemIdOf(addService(id, service, 1), 0);
		String adminToken = testUsers.adminBearer();

		mockMvc.perform(delete("/api/services/" + service.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString(service.getCode())));
		assertThat(serviceItemRepository.findById(service.getId())).isPresent();

		removeLineItem(vetToken(), id, itemId).andExpect(status().isOk());
		mockMvc.perform(delete("/api/services/" + service.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
				.andExpect(status().isNoContent());
		assertThat(serviceItemRepository.findById(service.getId())).isEmpty();
	}

	@Test
	void aMedicationUsedByALineItemCannotBeDeletedUntilTheItemIsRemoved() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		Medication medication = medication("10.00");
		long itemId = itemIdOf(addMedication(id, medication, 1), 0);
		String adminToken = testUsers.adminBearer();

		mockMvc.perform(delete("/api/medications/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString(medication.getSku())));
		assertThat(medicationRepository.findById(medication.getId())).isPresent();

		removeLineItem(vetToken(), id, itemId).andExpect(status().isOk());
		mockMvc.perform(delete("/api/medications/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
				.andExpect(status().isNoContent());
	}

	@Test
	void anUnreferencedServiceAndMedicationStillDeleteWith204() throws Exception {
		String adminToken = testUsers.adminBearer();
		ServiceItem service = service("10.00");
		Medication medication = medication("10.00");

		mockMvc.perform(delete("/api/services/" + service.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
				.andExpect(status().isNoContent());
		mockMvc.perform(delete("/api/medications/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
				.andExpect(status().isNoContent());
	}
}
