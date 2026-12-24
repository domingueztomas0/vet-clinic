package com.tomas.vetclinic.appointment;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Integration tests of {@code GET /api/pets/{petId}/history}. */
@SpringBootTest
@AutoConfigureMockMvc
class PetHistoryTest {

	private static final LocalDateTime DAY_1 = LocalDateTime.of(2030, 1, 10, 9, 0);

	private static final LocalDateTime DAY_2 = LocalDateTime.of(2030, 2, 10, 9, 0);

	private static final LocalDateTime DAY_3 = LocalDateTime.of(2030, 3, 10, 9, 0);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private AppointmentSeeder seeder;

	private ResultActions history(String bearer, Long petId, String query) throws Exception {
		return mockMvc.perform(get("/api/pets/" + petId + "/history" + query).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private ResultActions history(String bearer, Long petId) throws Exception {
		return history(bearer, petId, "");
	}

	@Test
	void listsAllAppointmentsOfThePetNewestFirstWithClinicalDetails() throws Exception {
		Pet pet = seeder.pet(seeder.owner());
		Pet otherPet = seeder.pet(seeder.owner());
		Employee vet = testUsers.createVet();
		Appointment oldest = seeder.appointment(pet, vet, AppointmentStatus.CLOSED, DAY_1);
		Appointment newest = seeder.appointment(pet, vet, AppointmentStatus.BOOKED, DAY_3);
		Appointment middle = seeder.appointment(pet, vet, AppointmentStatus.CANCELLED, DAY_2);
		seeder.appointment(otherPet, vet, AppointmentStatus.CLOSED, DAY_2);
		var medication = seeder.withNotesAndPrescription(oldest.getId(), "Sneezing", "Allergy");

		history(testUsers.adminBearer(), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id")
						.value(contains(newest.getId().intValue(), middle.getId().intValue(), oldest.getId().intValue())))
				.andExpect(jsonPath("$.page.totalElements").value(3))
				.andExpect(jsonPath("$.content[2].anamnesis").value("Sneezing"))
				.andExpect(jsonPath("$.content[2].diagnosis").value("Allergy"))
				.andExpect(jsonPath("$.content[2].prescriptions.length()").value(1))
				.andExpect(jsonPath("$.content[2].prescriptions[0].medicationName").value(medication.getName()))
				.andExpect(jsonPath("$.content[2].lineItems").isArray())
				.andExpect(jsonPath("$.content[0].pet.id").value(pet.getId()));
	}

	@Test
	void theNewestFirstOrderBreaksTiesByDescendingId() throws Exception {
		Pet pet = seeder.pet(seeder.owner());
		Employee vet = testUsers.createVet();
		Appointment first = seeder.appointment(pet, vet, AppointmentStatus.CLOSED, DAY_1);
		Appointment second = seeder.appointment(pet, vet, AppointmentStatus.CLOSED, DAY_1);

		history(testUsers.adminBearer(), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id").value(contains(second.getId().intValue(), first.getId().intValue())));
	}

	@Test
	void isPaginatedAndHonorsAnAllowedSort() throws Exception {
		Pet pet = seeder.pet(seeder.owner());
		Employee vet = testUsers.createVet();
		Appointment a = seeder.appointment(pet, vet, AppointmentStatus.CLOSED, DAY_1);
		Appointment b = seeder.appointment(pet, vet, AppointmentStatus.CLOSED, DAY_2);
		Appointment c = seeder.appointment(pet, vet, AppointmentStatus.CLOSED, DAY_3);
		String admin = testUsers.adminBearer();

		history(admin, pet.getId(), "?size=2&page=1").andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(a.getId()))
				.andExpect(jsonPath("$.page.size").value(2))
				.andExpect(jsonPath("$.page.number").value(1))
				.andExpect(jsonPath("$.page.totalElements").value(3))
				.andExpect(jsonPath("$.page.totalPages").value(2));
		history(admin, pet.getId(), "?sort=dateTime,asc").andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id")
						.value(contains(a.getId().intValue(), b.getId().intValue(), c.getId().intValue())));
	}

	@Test
	void aPetWithoutAppointmentsHasAnEmptyHistory() throws Exception {
		Pet pet = seeder.pet(seeder.owner());

		history(testUsers.adminBearer(), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0))
				.andExpect(jsonPath("$.page.totalElements").value(0));
	}

	@Test
	void aSoftDeletedPetStillShowsItsHistoryAndItsAppointmentsInTheList() throws Exception {
		Pet pet = seeder.pet(seeder.owner());
		Appointment appointment = seeder.appointment(pet, testUsers.createVet(), AppointmentStatus.CLOSED, DAY_1);
		seeder.softDeletePet(pet.getId());
		String admin = testUsers.adminBearer();

		history(admin, pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(appointment.getId()))
				.andExpect(jsonPath("$.content[0].pet.deleted").value(true))
				.andExpect(jsonPath("$.content[0].pet.name").value(pet.getName()));
		mockMvc.perform(get("/api/appointments").param("petId", pet.getId().toString())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(appointment.getId()))
				.andExpect(jsonPath("$.content[0].pet.deleted").value(true));
	}

	@Test
	void theHistoryOfAnActivePetWhoseOwnerIsSoftDeletedIsReturned() throws Exception {
		Owner owner = seeder.owner();
		Pet pet = seeder.pet(owner);
		Appointment appointment = seeder.appointment(pet, testUsers.createVet(), AppointmentStatus.CLOSED, DAY_1);
		seeder.softDeleteOwner(owner.getId());

		history(testUsers.adminBearer(), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(appointment.getId()))
				.andExpect(jsonPath("$.content[0].pet.deleted").value(false))
				.andExpect(jsonPath("$.content[0].owner.deleted").value(true))
				.andExpect(jsonPath("$.content[0].owner.fullName").value(owner.getFullName()));
	}

	@Test
	void returns404ForAPetThatDoesNotExist() throws Exception {
		history(testUsers.adminBearer(), Long.MAX_VALUE).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void aVetSeesOnlyTheirOwnAppointmentsOfThePet() throws Exception {
		Pet pet = seeder.pet(seeder.owner());
		Employee vet = testUsers.createVet();
		Employee otherVet = testUsers.createVet();
		Appointment own1 = seeder.appointment(pet, vet, AppointmentStatus.CLOSED, DAY_1);
		Appointment other = seeder.appointment(pet, otherVet, AppointmentStatus.CLOSED, DAY_2);
		Appointment own2 = seeder.appointment(pet, vet, AppointmentStatus.BOOKED, DAY_3);

		history(testUsers.bearer(vet), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id").value(contains(own2.getId().intValue(), own1.getId().intValue())))
				.andExpect(jsonPath("$.page.totalElements").value(2));
		history(testUsers.bearer(otherVet), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id").value(contains(other.getId().intValue())));
		history(testUsers.adminBearer(), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.page.totalElements").value(3));
	}

	@Test
	void aVetWithoutAppointmentsOfThePetGetsAnEmptyPageNotAnError() throws Exception {
		Pet pet = seeder.pet(seeder.owner());
		seeder.appointment(pet, testUsers.createVet(), AppointmentStatus.CLOSED, DAY_1);

		history(testUsers.vetBearer(), pet.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0))
				.andExpect(jsonPath("$.page.totalElements").value(0));
	}

	@Test
	void aVetStillGets404ForAPetThatDoesNotExist() throws Exception {
		history(testUsers.vetBearer(), Long.MAX_VALUE).andExpect(status().isNotFound());
	}

	@Test
	void returns400NamingAnUnknownSortPropertyForAnAdminAndForAVet() throws Exception {
		Pet pet = seeder.pet(seeder.owner());
		Employee vet = testUsers.createVet();
		seeder.appointment(pet, vet, AppointmentStatus.CLOSED, DAY_1);

		history(testUsers.adminBearer(), pet.getId(), "?sort=bogus").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.message").value(containsString("bogus")));
		history(testUsers.bearer(vet), pet.getId(), "?sort=bogus").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(containsString("bogus")));
	}

	@Test
	void returns400ForANestedSortProperty() throws Exception {
		Pet pet = seeder.pet(seeder.owner());

		history(testUsers.adminBearer(), pet.getId(), "?sort=owner.password").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(containsString("owner.password")));
		history(testUsers.vetBearer(), pet.getId(), "?sort=vet.passwordHash,desc").andExpect(status().isBadRequest());
	}

	@Test
	void theSortIsValidatedBeforeThePetIsLookedUp() throws Exception {
		history(testUsers.adminBearer(), Long.MAX_VALUE, "?sort=bogus").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(containsString("bogus")));
	}

	@Test
	void capsThePageSizeAtOneHundred() throws Exception {
		Pet pet = seeder.pet(seeder.owner());
		seeder.appointment(pet, testUsers.createVet(), AppointmentStatus.CLOSED, DAY_1);

		history(testUsers.adminBearer(), pet.getId(), "?size=100000").andExpect(status().isOk())
				.andExpect(jsonPath("$.page.size").value(lessThanOrEqualTo(100)));
	}

	@Test
	void returns401WithoutATokenAndRejectsAnInvalidOne() throws Exception {
		mockMvc.perform(get("/api/pets/1/history")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/pets/1/history").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-token"))
				.andExpect(status().isUnauthorized());
	}
}
