package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Rule 9: an owner with an open appointment cannot be soft-deleted, and history survives the soft deletion. */
@SpringBootTest
@AutoConfigureMockMvc
class OwnerDeleteGuardTest {

	private static final LocalDateTime WHEN = LocalDateTime.of(2030, 3, 10, 9, 0);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private AppointmentSeeder seeder;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private AppointmentStateMachine stateMachine;

	private ResultActions deleteOwner(Owner owner) throws Exception {
		return mockMvc.perform(delete("/api/owners/" + owner.getId()).header(HttpHeaders.AUTHORIZATION,
				testUsers.adminBearer()));
	}

	private ResultActions getAs(String bearer, String url) throws Exception {
		return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private boolean ownerIsDeleted(Owner owner) {
		return ownerRepository.findById(owner.getId()).orElseThrow().isDeleted();
	}

	@Test
	void theOpenStatusesTestedHereAreExactlyTheNonTerminalOnes() {
		Set<AppointmentStatus> expected = EnumSet.of(AppointmentStatus.BOOKED, AppointmentStatus.CHECKED_IN,
				AppointmentStatus.IN_PROGRESS, AppointmentStatus.ON_HOLD, AppointmentStatus.READY,
				AppointmentStatus.PAID);

		assertThat(stateMachine.openStatuses()).containsExactlyInAnyOrderElementsOf(expected);
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "CLOSED", "CANCELLED" }, mode = EnumSource.Mode.EXCLUDE)
	void returns409AndKeepsTheOwnerActiveWhileAPetHasAnOpenAppointment(AppointmentStatus status) throws Exception {
		Owner owner = seeder.owner();
		Pet pet = seeder.pet(owner);
		Employee vet = testUsers.createVet();
		seeder.appointment(pet, vet, status, WHEN);

		deleteOwner(owner).andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value(containsString("open appointments")));

		assertThat(ownerIsDeleted(owner)).isFalse();
		getAs(testUsers.adminBearer(), "/api/owners/" + owner.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.deleted").value(false));
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "CLOSED", "CANCELLED" })
	void returns200WithTheOwnerBodyWhenThePetsHaveOnlyFinishedAppointments(AppointmentStatus status) throws Exception {
		Owner owner = seeder.owner();
		Pet pet = seeder.pet(owner);
		Employee vet = testUsers.createVet();
		seeder.appointment(pet, vet, status, WHEN);

		deleteOwner(owner).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(owner.getId()))
				.andExpect(jsonPath("$.deleted").value(true))
				.andExpect(jsonPath("$.deletedAt").isString());

		assertThat(ownerIsDeleted(owner)).isTrue();
	}

	@Test
	void returns200WhenTheOwnerHasPetsWithoutAppointments() throws Exception {
		Owner owner = seeder.owner();
		seeder.pet(owner);

		deleteOwner(owner).andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));
	}

	@Test
	void returns200WhenTheOwnerHasNoPets() throws Exception {
		Owner owner = seeder.owner();

		deleteOwner(owner).andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));
	}

	@Test
	void returns409WhenOnlyOneOfSeveralPetsHasAnOpenAppointment() throws Exception {
		Owner owner = seeder.owner();
		Employee vet = testUsers.createVet();
		seeder.appointment(seeder.pet(owner), vet, AppointmentStatus.CLOSED, WHEN);
		seeder.appointment(seeder.pet(owner), vet, AppointmentStatus.CANCELLED, WHEN);
		seeder.appointment(seeder.pet(owner), vet, AppointmentStatus.ON_HOLD, WHEN);

		deleteOwner(owner).andExpect(status().isConflict());

		assertThat(ownerIsDeleted(owner)).isFalse();
	}

	@Test
	void returns409WhenASoftDeletedPetStillHasAnOpenAppointment() throws Exception {
		Owner owner = seeder.owner();
		Pet pet = seeder.pet(owner);
		seeder.appointment(pet, testUsers.createVet(), AppointmentStatus.CHECKED_IN, WHEN);
		mockMvc.perform(delete("/api/pets/" + pet.getId()).header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deleted").value(true));

		deleteOwner(owner).andExpect(status().isConflict());

		assertThat(ownerIsDeleted(owner)).isFalse();
	}

	@Test
	void anOpenAppointmentOfAnotherOwnerDoesNotBlockTheDeletion() throws Exception {
		Owner owner = seeder.owner();
		seeder.appointment(seeder.pet(owner), testUsers.createVet(), AppointmentStatus.CLOSED, WHEN);
		Owner other = seeder.owner();
		seeder.appointment(seeder.pet(other), testUsers.createVet(), AppointmentStatus.BOOKED, WHEN);

		deleteOwner(owner).andExpect(status().isOk());

		assertThat(ownerIsDeleted(other)).isFalse();
	}

	@Test
	void theOwnerCanBeDeletedOnceTheLastOpenAppointmentIsFinished() throws Exception {
		Owner owner = seeder.owner();
		Appointment appointment = seeder.appointment(seeder.pet(owner), testUsers.createVet(), AppointmentStatus.BOOKED,
				WHEN);
		String admin = testUsers.adminBearer();
		deleteOwner(owner).andExpect(status().isConflict());

		mockMvc.perform(post("/api/appointments/" + appointment.getId() + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"targetStatus\":\"CANCELLED\",\"reason\":\"Owner called\"}"))
				.andExpect(status().isOk());

		deleteOwner(owner).andExpect(status().isOk());
	}

	@Test
	void afterTheDeletionTheOwnerAndPetsAreHiddenButHistoryAndTheAppointmentRemain() throws Exception {
		Owner owner = seeder.owner();
		Pet pet = seeder.pet(owner);
		Employee vet = testUsers.createVet();
		Appointment appointment = seeder.appointment(pet, vet, AppointmentStatus.CLOSED, WHEN);
		var medication = seeder.withNotesAndPrescription(appointment.getId(), "Limping for a week", "Sprain");
		String admin = testUsers.adminBearer();

		deleteOwner(owner).andExpect(status().isOk());

		getAs(admin, "/api/owners/" + owner.getId()).andExpect(status().isNotFound());
		getAs(admin, "/api/owners?size=100&sort=id,desc").andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id").value(not(hasItem(owner.getId().intValue()))));
		getAs(admin, "/api/pets?size=100&sort=id,desc").andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id").value(not(hasItem(pet.getId().intValue()))));
		getAs(admin, "/api/search?q=" + owner.getPhone().replace("+", "%2B")).andExpect(status().isOk())
				.andExpect(jsonPath("$.owners").value(empty()))
				.andExpect(jsonPath("$.pets").value(empty()));
		getAs(admin, "/api/search?petName=" + pet.getName().replace(" ", "%20")).andExpect(status().isOk())
				.andExpect(jsonPath("$.pets").value(empty()));

		getAs(admin, "/api/pets/" + pet.getId() + "/history").andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(appointment.getId()))
				.andExpect(jsonPath("$.content[0].anamnesis").value("Limping for a week"))
				.andExpect(jsonPath("$.content[0].diagnosis").value("Sprain"))
				.andExpect(jsonPath("$.content[0].prescriptions.length()").value(1))
				.andExpect(jsonPath("$.content[0].prescriptions[0].medicationId").value(medication.getId()));
		getAs(admin, "/api/appointments/" + appointment.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.pet.id").value(pet.getId()))
				.andExpect(jsonPath("$.pet.name").value(pet.getName()))
				.andExpect(jsonPath("$.owner.id").value(owner.getId()))
				.andExpect(jsonPath("$.owner.fullName").value(owner.getFullName()))
				.andExpect(jsonPath("$.owner.phone").value(owner.getPhone()))
				.andExpect(jsonPath("$.owner.deleted").value(true))
				.andExpect(jsonPath("$.diagnosis").value("Sprain"));
		getAs(admin, "/api/appointments?petId=" + pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].pet.name").value(pet.getName()))
				.andExpect(jsonPath("$.content[0].owner.fullName").value(owner.getFullName()))
				.andExpect(jsonPath("$.content[0].owner.deleted").value(true));
	}

	@Test
	void aPetSoftDeletedDirectlyDoesNotBreakItsExistingAppointments() throws Exception {
		Owner owner = seeder.owner();
		Pet pet = seeder.pet(owner);
		Appointment appointment = seeder.appointment(pet, testUsers.createVet(), AppointmentStatus.BOOKED, WHEN);
		String admin = testUsers.adminBearer();

		mockMvc.perform(delete("/api/pets/" + pet.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk());

		getAs(admin, "/api/appointments/" + appointment.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.pet.name").value(pet.getName()))
				.andExpect(jsonPath("$.pet.deleted").value(true))
				.andExpect(jsonPath("$.owner.deleted").value(false));
	}
}
