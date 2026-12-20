package com.tomas.vetclinic.appointment;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class AppointmentControllerIntegrationTest {

	private static final AtomicLong PHONE_SEQUENCE = new AtomicLong(900_000_000L);
	private static final LocalDateTime BASE = LocalDateTime.of(2031, 3, 10, 9, 0);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private PetRepository petRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private Clock clock;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void adminCreatesAppointmentAndResponseShowsBookedStatusAndZeroTotals() throws Exception {
		Employee admin = testUsers.createAdmin();
		Employee vet = testUsers.createVet();
		Pet pet = createPet("Rex");

		create(testUsers.bearer(admin), pet.getId(), vet.getId(), BASE, "Limping")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.pet.id").value(pet.getId()))
				.andExpect(jsonPath("$.pet.name").value("Rex"))
				.andExpect(jsonPath("$.vet.id").value(vet.getId()))
				.andExpect(jsonPath("$.responsibleAdminId").value(admin.getId()))
				.andExpect(jsonPath("$.complaint").value("Limping"))
				.andExpect(jsonPath("$.dateTime").value("2031-03-10T09:00:00"))
				.andExpect(jsonPath("$.total").value(0))
				.andExpect(jsonPath("$.balance").value(0));
	}

	@Test
	void vetGets403OnCreateAndNoTokenGets401() throws Exception {
		Employee vet = testUsers.createVet();
		Pet pet = createPet("Rex");

		create(testUsers.bearer(vet), pet.getId(), vet.getId(), BASE, "Cough").andExpect(status().isForbidden());
		mockMvc.perform(post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/appointments")).andExpect(status().isUnauthorized());
	}

	@Test
	void returns400ForMissingRequiredFields() throws Exception {
		String admin = testUsers.adminBearer();
		mockMvc.perform(post("/api/appointments").header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("petId")))
				.andExpect(jsonPath("$.details[*].field", hasItem("vetId")))
				.andExpect(jsonPath("$.details[*].field", hasItem("dateTime")))
				.andExpect(jsonPath("$.details[*].field", hasItem("complaint")));
	}

	@Test
	void returns409WhenCreatingForSoftDeletedPetOrPetOfDeletedOwner() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();

		Pet deletedPet = createPet("Gone");
		deletedPet.markDeleted(clock.instant());
		petRepository.save(deletedPet);
		create(admin, deletedPet.getId(), vet.getId(), BASE, "Check").andExpect(status().isConflict());

		Pet orphan = createPet("Orphan");
		Owner owner = ownerRepository.findById(orphan.getOwner().getId()).orElseThrow();
		owner.markDeleted(clock.instant());
		ownerRepository.save(owner);
		create(admin, orphan.getId(), vet.getId(), BASE, "Check").andExpect(status().isConflict());
	}

	@Test
	void returns404ForMissingPetOrVetAnd400ForInactiveOrNonVetEmployee() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		Pet pet = createPet("Rex");

		create(admin, 999_999L, vet.getId(), BASE, "Check").andExpect(status().isNotFound());
		create(admin, pet.getId(), 999_999L, BASE, "Check").andExpect(status().isNotFound());
		create(admin, pet.getId(), testUsers.createEmployee(EmployeeRole.VET, false).getId(), BASE, "Check")
				.andExpect(status().isBadRequest());
		create(admin, pet.getId(), testUsers.createAdmin().getId(), BASE, "Check")
				.andExpect(status().isBadRequest());
	}

	@Test
	void vetGets403OnAnotherVetsAppointmentAnd200OnOwn() throws Exception {
		Employee vetA = testUsers.createVet();
		Employee vetB = testUsers.createVet();
		String admin = testUsers.adminBearer();
		long id = createAppointment(admin, createPet("Rex"), vetB, BASE);

		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, testUsers.bearer(vetA)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, testUsers.bearer(vetB)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id));
		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/appointments/999999").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
	}

	@Test
	void vetListNeverContainsAnotherVetsAppointmentsEvenWithVetIdFilter() throws Exception {
		Employee vetA = testUsers.createVet();
		Employee vetB = testUsers.createVet();
		String admin = testUsers.adminBearer();
		Pet pet = createPet("Rex");
		long ownId = createAppointment(admin, pet, vetA, BASE);
		long otherId = createAppointment(admin, pet, vetB, BASE.plusHours(1));
		String bearerA = testUsers.bearer(vetA);

		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.header(HttpHeaders.AUTHORIZATION, bearerA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(ownId));
		mockMvc.perform(get("/api/appointments").param("vetId", vetB.getId().toString())
				.header(HttpHeaders.AUTHORIZATION, bearerA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0))
				.andExpect(jsonPath("$.page.totalElements").value(0));
		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.content[*].id", hasItem((int) otherId)));
	}

	@Test
	void listFiltersByDateRange() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		Pet pet = createPet("Rex");
		long early = createAppointment(admin, pet, vet, BASE);
		long middle = createAppointment(admin, pet, vet, BASE.plusDays(5));
		long late = createAppointment(admin, pet, vet, BASE.plusDays(10));

		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.param("from", BASE.plusDays(1).toString()).param("to", BASE.plusDays(6).toString())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(middle));
		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.param("from", BASE.plusDays(5).toString())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.content[0].id").value(late))
				.andExpect(jsonPath("$.content[1].id").value(middle));
		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.param("to", BASE.toString())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(early));
	}

	@Test
	void listFiltersByVet() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vetA = testUsers.createVet();
		Employee vetB = testUsers.createVet();
		Pet pet = createPet("Rex");
		createAppointment(admin, pet, vetA, BASE);
		long forB = createAppointment(admin, pet, vetB, BASE);

		mockMvc.perform(get("/api/appointments").param("vetId", vetB.getId().toString())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(forB));
	}

	@Test
	void listFiltersByPet() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		Pet first = createPet("First");
		Pet second = createPet("Second");
		createAppointment(admin, first, vet, BASE);
		long forSecond = createAppointment(admin, second, vet, BASE);

		mockMvc.perform(get("/api/appointments").param("petId", second.getId().toString())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(forSecond));
	}

	@Test
	void listFiltersByStatus() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		Pet pet = createPet("Rex");
		createAppointment(admin, pet, vet, BASE);
		long checkedIn = createAppointment(admin, pet, vet, BASE.plusHours(1));
		setStatus(checkedIn, AppointmentStatus.CHECKED_IN);

		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.param("status", "CHECKED_IN").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(checkedIn))
				.andExpect(jsonPath("$.content[0].status").value("CHECKED_IN"));
		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.param("status", "BOOKED").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content.length()").value(1));
		mockMvc.perform(get("/api/appointments").param("status", "NOPE")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isBadRequest());
	}

	@Test
	void assignedVetEditsClinicalNotesWhileInEditableStatus() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		long id = createAppointment(admin, createPet("Rex"), vet, BASE);
		setStatus(id, AppointmentStatus.IN_PROGRESS);

		patchNotes(testUsers.bearer(vet), id, Map.of("anamnesis", "Two days", "diagnosis", "Sprain"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.anamnesis").value("Two days"))
				.andExpect(jsonPath("$.diagnosis").value("Sprain"));
		patchNotes(testUsers.bearer(vet), id, Map.of("examinationNotes", "Swollen paw"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.anamnesis").value("Two days"))
				.andExpect(jsonPath("$.examinationNotes").value("Swollen paw"));
		mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.diagnosis").value("Sprain"));
	}

	@Test
	void clinicalNotesAreAllowedOnlyInCheckedInInProgressAndOnHold() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		String bearer = testUsers.bearer(vet);
		for (AppointmentStatus s : AppointmentStatus.values()) {
			long id = createAppointment(admin, createPet("P-" + s), vet, BASE);
			setStatus(id, s);
			boolean editable = s == AppointmentStatus.CHECKED_IN || s == AppointmentStatus.IN_PROGRESS
					|| s == AppointmentStatus.ON_HOLD;
			patchNotes(bearer, id, Map.of("diagnosis", "x"))
					.andExpect(editable ? status().isOk() : status().isConflict());
		}
	}

	@Test
	void clinicalNotesReturn403ForAdminAndForAnotherVetAnd401WithoutToken() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		long id = createAppointment(admin, createPet("Rex"), vet, BASE);
		setStatus(id, AppointmentStatus.IN_PROGRESS);

		patchNotes(admin, id, Map.of("diagnosis", "x")).andExpect(status().isForbidden());
		patchNotes(testUsers.vetBearer(), id, Map.of("diagnosis", "x")).andExpect(status().isForbidden());
		mockMvc.perform(patch("/api/appointments/" + id + "/clinical-notes")
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
	}

	private Pet createPet(String name) {
		Owner owner = ownerRepository.save(new Owner("Owner " + name, "+" + PHONE_SEQUENCE.incrementAndGet(), null));
		Pet pet = new Pet(owner);
		pet.update(name, Species.DOG, null, Sex.UNKNOWN, null, null, null, null);
		return petRepository.save(pet);
	}

	private void setStatus(long appointmentId, AppointmentStatus status) {
		jdbcTemplate.update("update appointments set status = ? where id = ?", status.name(), appointmentId);
	}

	private long createAppointment(String bearer, Pet pet, Employee vet, LocalDateTime when) throws Exception {
		String body = create(bearer, pet.getId(), vet.getId(), when, "Check-up")
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(body).get("id").asLong();
	}

	private ResultActions create(String bearer, Long petId, Long vetId, LocalDateTime when, String complaint)
			throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("petId", petId);
		body.put("vetId", vetId);
		body.put("dateTime", when.toString());
		body.put("complaint", complaint);
		return mockMvc.perform(post("/api/appointments").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
	}

	private ResultActions patchNotes(String bearer, long id, Map<String, Object> body) throws Exception {
		return mockMvc.perform(patch("/api/appointments/" + id + "/clinical-notes")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(body)));
	}
}
