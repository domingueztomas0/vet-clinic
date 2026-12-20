package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.MedicationRepository;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class PetHistoryIntegrationTest {

	private static final AtomicLong PHONE_SEQUENCE = new AtomicLong(970_000_000L);
	private static final AtomicLong NAME_SEQUENCE = new AtomicLong();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private PetRepository petRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ObjectMapper objectMapper;

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "CLOSED", "CANCELLED" }, mode = EnumSource.Mode.EXCLUDE)
	void returns409WhenDeletingAnOwnerWhoseAppointmentIsNotClosedOrCancelled(AppointmentStatus status)
			throws Exception {
		Employee vet = testUsers.createVet();
		Owner owner = createOwner();
		long appointmentId = createAppointment(createPet(owner), vet, status);

		deleteOwner(testUsers.adminBearer(), owner.getId()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409));

		assertThat(isOwnerDeleted(owner.getId())).isFalse();
		mockMvc.perform(get("/api/owners/" + owner.getId()).header(HttpHeaders.AUTHORIZATION,
				testUsers.adminBearer())).andExpect(status().isOk());
		assertThat(statusOf(appointmentId)).isEqualTo(status.name());
	}

	@Test
	void returns409WhenAnyOfSeveralPetsHasAnOpenAppointmentEvenIfOthersAreClosed() throws Exception {
		Employee vet = testUsers.createVet();
		Owner owner = createOwner();
		createAppointment(createPet(owner), vet, AppointmentStatus.CLOSED);
		createAppointment(createPet(owner), vet, AppointmentStatus.CANCELLED);
		createAppointment(createPet(owner), vet, AppointmentStatus.READY);

		deleteOwner(testUsers.adminBearer(), owner.getId()).andExpect(status().isConflict());

		assertThat(isOwnerDeleted(owner.getId())).isFalse();
	}

	@Test
	void returns204WhenDeletingAnOwnerWithoutPetsOrWithoutAppointments() throws Exception {
		Owner withoutPets = createOwner();
		Owner withoutAppointments = createOwner();
		createPet(withoutAppointments);

		deleteOwner(testUsers.adminBearer(), withoutPets.getId()).andExpect(status().isNoContent());
		deleteOwner(testUsers.adminBearer(), withoutAppointments.getId()).andExpect(status().isNoContent());

		assertThat(isOwnerDeleted(withoutPets.getId())).isTrue();
		assertThat(isOwnerDeleted(withoutAppointments.getId())).isTrue();
	}

	@Test
	void keepsHistoryAndAppointmentsVisibleAfterAnOwnerWithOnlyClosedAndCancelledAppointmentsIsDeleted()
			throws Exception {
		Employee vet = testUsers.createVet();
		String adminBearer = testUsers.adminBearer();
		String vetBearer = testUsers.bearer(vet);
		Owner owner = createOwner();
		Pet pet = createPet(owner);
		Medication medication = medicationRepository.save(new Medication("INC14-M" + NAME_SEQUENCE.incrementAndGet(),
				"Medication", "tablet", new BigDecimal("1.00"), new BigDecimal("10.00")));
		long closedId = createAppointment(pet, vet, AppointmentStatus.IN_PROGRESS);
		mockMvc.perform(patch("/api/appointments/" + closedId + "/clinical-notes")
				.header(HttpHeaders.AUTHORIZATION, vetBearer).contentType(MediaType.APPLICATION_JSON)
				.content("{\"diagnosis\": \"Otitis\", \"anamnesis\": \"Scratching\"}")).andExpect(status().isOk());
		mockMvc.perform(post("/api/appointments/" + closedId + "/prescriptions")
				.header(HttpHeaders.AUTHORIZATION, vetBearer).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("medicationId", medication.getId(), "dosage", "1 tablet",
						"frequency", "twice a day", "courseDays", 5))))
				.andExpect(status().isCreated());
		setStatus(closedId, AppointmentStatus.CLOSED);
		long cancelledId = createAppointment(pet, vet, AppointmentStatus.CANCELLED);

		deleteOwner(adminBearer, owner.getId()).andExpect(status().isNoContent());

		mockMvc.perform(get("/api/owners").param("size", "1000").header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(jsonPath("$.content[?(@.id==" + owner.getId() + ")]").value(empty()));
		mockMvc.perform(get("/api/owners/" + owner.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/pets").param("ownerId", owner.getId().toString())
				.header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.content").value(empty()));
		mockMvc.perform(get("/api/search").param("q", owner.getFullName()).header(HttpHeaders.AUTHORIZATION,
				adminBearer)).andExpect(status().isOk()).andExpect(jsonPath("$.owners").value(empty()))
				.andExpect(jsonPath("$.pets").value(empty()));
		mockMvc.perform(get("/api/search").param("q", pet.getName()).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(jsonPath("$.pets").value(empty()));

		JsonNode history = body(history(adminBearer, pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2)));
		assertThat(history.get("content").findValuesAsString("status")).containsExactlyInAnyOrder("CLOSED",
				"CANCELLED");
		JsonNode closed = findById(history.get("content"), closedId);
		assertThat(closed.get("diagnosis").asString()).isEqualTo("Otitis");
		assertThat(closed.get("anamnesis").asString()).isEqualTo("Scratching");
		assertThat(closed.get("prescriptions").size()).isEqualTo(1);
		assertThat(closed.get("prescriptions").get(0).get("dosage").asString()).isEqualTo("1 tablet");
		assertThat(closed.has("lineItems")).isTrue();
		mockMvc.perform(get("/api/appointments/" + closedId).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isOk()).andExpect(jsonPath("$.pet.id").value(pet.getId()))
				.andExpect(jsonPath("$.pet.name").value(pet.getName()))
				.andExpect(jsonPath("$.pet.ownerId").value(owner.getId()))
				.andExpect(jsonPath("$.diagnosis").value("Otitis"));
		mockMvc.perform(get("/api/appointments/" + cancelledId).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString()).param("size", "50")
				.header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2));
	}

	@Test
	void aPetSoftDeletedDirectlyStillShowsInTheHistoryAndInTheAppointmentList() throws Exception {
		Employee vet = testUsers.createVet();
		String adminBearer = testUsers.adminBearer();
		Owner owner = createOwner();
		Pet pet = createPet(owner);
		long appointmentId = createAppointment(pet, vet, AppointmentStatus.BOOKED);

		mockMvc.perform(delete("/api/pets/" + pet.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/pets/" + pet.getId()).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isNotFound());
		history(adminBearer, pet.getId()).andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(appointmentId));
		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].pet.name").value(pet.getName()));
		mockMvc.perform(get("/api/appointments/" + appointmentId).header(HttpHeaders.AUTHORIZATION, adminBearer))
				.andExpect(status().isOk()).andExpect(jsonPath("$.pet.id").value(pet.getId()));
	}

	@Test
	void aVetSeesOnlyTheirOwnAppointmentsOfThePetInTheHistory() throws Exception {
		Employee vetA = testUsers.createVet();
		Employee vetB = testUsers.createVet();
		Pet pet = createPet(createOwner());
		long ofA = createAppointment(pet, vetA, AppointmentStatus.CLOSED);
		long ofB = createAppointment(pet, vetB, AppointmentStatus.CLOSED);

		history(testUsers.bearer(vetA), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1)).andExpect(jsonPath("$.content[0].id").value(ofA))
				.andExpect(jsonPath("$.page.totalElements").value(1));
		history(testUsers.bearer(vetB), pet.getId()).andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(ofB));
		history(testUsers.vetBearer(), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content").value(empty()));
		history(testUsers.adminBearer(), pet.getId()).andExpect(jsonPath("$.content.length()").value(2));
	}

	@Test
	void listsTheHistoryNewestFirstAndPaginated() throws Exception {
		Employee vet = testUsers.createVet();
		String adminBearer = testUsers.adminBearer();
		Pet pet = createPet(createOwner());
		long oldest = createAppointmentAt(pet, vet, AppointmentStatus.CLOSED, LocalDateTime.of(2030, 1, 1, 9, 0));
		long newest = createAppointmentAt(pet, vet, AppointmentStatus.CLOSED, LocalDateTime.of(2032, 1, 1, 9, 0));
		long middle = createAppointmentAt(pet, vet, AppointmentStatus.CLOSED, LocalDateTime.of(2031, 1, 1, 9, 0));

		history(adminBearer, pet.getId()).andExpect(jsonPath("$.content[0].id").value(newest))
				.andExpect(jsonPath("$.content[1].id").value(middle))
				.andExpect(jsonPath("$.content[2].id").value(oldest))
				.andExpect(jsonPath("$.page.totalElements").value(3));
		mockMvc.perform(get("/api/pets/" + pet.getId() + "/history").param("size", "2").param("page", "1")
				.header(HttpHeaders.AUTHORIZATION, adminBearer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1)).andExpect(jsonPath("$.content[0].id").value(oldest))
				.andExpect(jsonPath("$.page.totalElements").value(3));
	}

	@Test
	void returns404ForAnUnknownPetAnd401WithoutToken() throws Exception {
		history(testUsers.adminBearer(), 9_999_999L).andExpect(status().isNotFound());
		history(testUsers.vetBearer(), 9_999_999L).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/pets/1/history")).andExpect(status().isUnauthorized());
	}

	private ResultActions history(String bearer, long petId) throws Exception {
		return mockMvc.perform(get("/api/pets/" + petId + "/history").header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private ResultActions deleteOwner(String bearer, long ownerId) throws Exception {
		return mockMvc.perform(delete("/api/owners/" + ownerId).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private Owner createOwner() {
		long n = NAME_SEQUENCE.incrementAndGet();
		return ownerRepository.save(new Owner("Zq14Owner" + n + System.nanoTime(),
				"+" + PHONE_SEQUENCE.incrementAndGet(), null));
	}

	private Pet createPet(Owner owner) {
		Pet pet = new Pet(owner);
		pet.update("Zq14Pet" + NAME_SEQUENCE.incrementAndGet() + System.nanoTime(), Species.DOG, null, Sex.UNKNOWN,
				null, null, null, null);
		return petRepository.save(pet);
	}

	private long createAppointment(Pet pet, Employee vet, AppointmentStatus status) throws Exception {
		return createAppointmentAt(pet, vet, status, LocalDateTime.of(2035, 2, 3, 9, 0));
	}

	private long createAppointmentAt(Pet pet, Employee vet, AppointmentStatus status, LocalDateTime dateTime)
			throws Exception {
		Map<String, Object> body = Map.of("petId", pet.getId(), "vetId", vet.getId(), "dateTime", dateTime.toString(),
				"complaint", "Check-up");
		String response = mockMvc.perform(post("/api/appointments")
				.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(body))).andExpect(status().isCreated()).andReturn()
				.getResponse().getContentAsString();
		long id = objectMapper.readTree(response).get("id").asLong();
		setStatus(id, status);
		return id;
	}

	private void setStatus(long appointmentId, AppointmentStatus status) {
		jdbcTemplate.update("update appointments set status = ? where id = ?", status.name(), appointmentId);
	}

	private String statusOf(long id) {
		return jdbcTemplate.queryForObject("select status from appointments where id = ?", String.class, id);
	}

	private boolean isOwnerDeleted(long ownerId) {
		return Boolean.TRUE.equals(jdbcTemplate.queryForObject("select deleted from owners where id = ?",
				Boolean.class, ownerId));
	}

	private JsonNode findById(JsonNode array, long id) {
		for (JsonNode node : array) {
			if (node.get("id").asLong() == id) {
				return node;
			}
		}
		throw new AssertionError("No element with id " + id + " in " + List.of(array.toString()));
	}

	private JsonNode body(ResultActions actions) throws Exception {
		return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
	}
}
