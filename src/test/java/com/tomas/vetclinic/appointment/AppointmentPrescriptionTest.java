package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.jayway.jsonpath.JsonPath;
import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.MedicationRepository;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Integration tests of the prescription endpoints of an appointment. */
@SpringBootTest
@AutoConfigureMockMvc
class AppointmentPrescriptionTest {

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
	private MedicationRepository medicationRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private Employee admin;

	private Employee vet;

	private Appointment seed(AppointmentStatus status) {
		admin = testUsers.createAdmin();
		vet = testUsers.createVet();
		Owner owner = ownerRepository.save(new Owner("Prescription Owner",
				"+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L), null));
		Pet pet = petRepository.save(new Pet(owner, "Prescription Pet", Species.CAT));
		Appointment appointment = new Appointment(LocalDateTime.of(2030, 6, 1, 9, 0), pet, vet, admin, "Cough");
		appointment.setStatus(status);
		return appointmentRepository.save(appointment);
	}

	private Medication medication() {
		String sku = "RX-" + UUID.randomUUID();
		return medicationRepository.save(
				new Medication(sku, "Medication " + sku, "syrup", new BigDecimal("2.00"), new BigDecimal("5.00")));
	}

	private String body(Medication medication) {
		return "{\"medicationId\":" + medication.getId()
				+ ",\"dosage\":\"5 ml\",\"frequency\":\"twice a day\",\"courseDays\":7}";
	}

	private ResultActions add(String bearer, Long appointmentId, String body) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + appointmentId + "/prescriptions")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions remove(String bearer, Long appointmentId, Long prescriptionId) throws Exception {
		return mockMvc.perform(delete("/api/appointments/" + appointmentId + "/prescriptions/" + prescriptionId)
				.header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private long prescriptionId(ResultActions result, int index) throws Exception {
		String json = result.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(json, "$.prescriptions[" + index + "].id")).longValue();
	}

	private long prescriptionCount(Long appointmentId) {
		return jdbcTemplate.queryForObject("select count(*) from prescriptions where appointment_id = ?", Long.class,
				appointmentId);
	}

	private long auditCount(Long appointmentId) {
		return jdbcTemplate.queryForObject(
				"select count(*) from audit_logs where entity_type = 'APPOINTMENT' and entity_id = ?", Long.class,
				appointmentId);
	}

	@Test
	void aPrescriptionIsCreatedShownInTheAppointmentAndRemoved() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		Medication medication = medication();
		String vetToken = testUsers.bearer(vet);

		ResultActions created = add(vetToken, id, body(medication)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.prescriptions.length()").value(1))
				.andExpect(jsonPath("$.prescriptions[0].medicationId").value(medication.getId()))
				.andExpect(jsonPath("$.prescriptions[0].medicationName").value(medication.getName()))
				.andExpect(jsonPath("$.prescriptions[0].dosage").value("5 ml"))
				.andExpect(jsonPath("$.prescriptions[0].frequency").value("twice a day"))
				.andExpect(jsonPath("$.prescriptions[0].courseDays").value(7))
				.andExpect(jsonPath("$.version").value(1))
				.andExpect(content().string(containsString("\"total\":0.00")));
		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, vetToken))
				.andExpect(status().isOk()).andExpect(jsonPath("$.prescriptions.length()").value(1));

		remove(vetToken, id, prescriptionId(created, 0)).andExpect(status().isOk())
				.andExpect(jsonPath("$.prescriptions.length()").value(0)).andExpect(jsonPath("$.version").value(2));
		assertThat(prescriptionCount(id)).isZero();
		assertThat(auditCount(id)).isZero();
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "BOOKED", "READY", "PAID", "CLOSED", "CANCELLED" })
	void returns409WhenTheAppointmentIsNotEditable(AppointmentStatus current) throws Exception {
		Long id = seed(current).getId();

		add(testUsers.bearer(vet), id, body(medication())).andExpect(status().isConflict());

		assertThat(prescriptionCount(id)).isZero();
		assertThat(auditCount(id)).isZero();
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "CHECKED_IN", "IN_PROGRESS", "ON_HOLD" })
	void addsAndRemovesWhileTheAppointmentIsEditable(AppointmentStatus current) throws Exception {
		Long id = seed(current).getId();
		String vetToken = testUsers.bearer(vet);

		ResultActions created = add(vetToken, id, body(medication())).andExpect(status().isCreated());
		remove(vetToken, id, prescriptionId(created, 0)).andExpect(status().isOk());
	}

	@Test
	void removingIsRejectedWith409WhenTheAppointmentIsNotEditable() throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);
		Long id = appointment.getId();
		long prescriptionId = prescriptionId(add(testUsers.bearer(vet), id, body(medication())), 0);
		appointment = appointmentRepository.findById(id).orElseThrow();
		appointment.setStatus(AppointmentStatus.READY);
		appointmentRepository.save(appointment);

		remove(testUsers.bearer(vet), id, prescriptionId).andExpect(status().isConflict());

		assertThat(prescriptionCount(id)).isEqualTo(1L);
	}

	@Test
	void returns400ForAnInvalidBody() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		String vetToken = testUsers.bearer(vet);
		Long medicationId = medication().getId();

		add(vetToken, id, "{\"dosage\":\"5 ml\",\"frequency\":\"daily\",\"courseDays\":7}")
				.andExpect(status().isBadRequest());
		add(vetToken, id, "{\"medicationId\":" + medicationId + ",\"dosage\":\" \",\"frequency\":\"daily\","
				+ "\"courseDays\":7}").andExpect(status().isBadRequest());
		add(vetToken, id, "{\"medicationId\":" + medicationId + ",\"dosage\":\"5 ml\",\"frequency\":\"\","
				+ "\"courseDays\":7}").andExpect(status().isBadRequest());
		add(vetToken, id, "{\"medicationId\":" + medicationId + ",\"dosage\":\"5 ml\",\"frequency\":\"daily\","
				+ "\"courseDays\":0}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].field").value("courseDays"));

		assertThat(prescriptionCount(id)).isZero();
	}

	@Test
	void anotherVetAndAnAdminGet403() throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);
		Long id = appointment.getId();
		Medication medication = medication();
		long prescriptionId = prescriptionId(add(testUsers.bearer(vet), id, body(medication)), 0);

		add(testUsers.vetBearer(), id, body(medication)).andExpect(status().isForbidden());
		add(testUsers.bearer(admin), id, body(medication)).andExpect(status().isForbidden());
		remove(testUsers.vetBearer(), id, prescriptionId).andExpect(status().isForbidden());
		remove(testUsers.bearer(admin), id, prescriptionId).andExpect(status().isForbidden());

		assertThat(prescriptionCount(id)).isEqualTo(1L);
	}

	@Test
	void returns404ForAnUnknownAppointmentMedicationOrPrescriptionAndForAnotherAppointmentsPrescription()
			throws Exception {
		Long first = seed(AppointmentStatus.IN_PROGRESS).getId();
		long prescriptionId = prescriptionId(add(testUsers.bearer(vet), first, body(medication())), 0);
		Long second = seed(AppointmentStatus.IN_PROGRESS).getId();
		String vetToken = testUsers.bearer(vet);

		add(vetToken, Long.MAX_VALUE, body(medication())).andExpect(status().isNotFound());
		add(vetToken, second, "{\"medicationId\":" + Long.MAX_VALUE
				+ ",\"dosage\":\"5 ml\",\"frequency\":\"daily\",\"courseDays\":3}").andExpect(status().isNotFound());
		remove(vetToken, second, Long.MAX_VALUE).andExpect(status().isNotFound());
		remove(vetToken, second, prescriptionId).andExpect(status().isNotFound());

		assertThat(prescriptionCount(first)).isEqualTo(1L);
	}

	@Test
	void aMedicationUsedOnlyByAPrescriptionCannotBeDeletedUntilThePrescriptionIsRemoved() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		Medication medication = medication();
		String vetToken = testUsers.bearer(vet);
		String adminToken = testUsers.adminBearer();
		long prescriptionId = prescriptionId(add(vetToken, id, body(medication)), 0);

		mockMvc.perform(delete("/api/medications/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString(medication.getSku())));
		assertThat(medicationRepository.findById(medication.getId())).isPresent();

		remove(vetToken, id, prescriptionId).andExpect(status().isOk());
		mockMvc.perform(delete("/api/medications/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
				.andExpect(status().isNoContent());
	}
}
