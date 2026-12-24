package com.tomas.vetclinic.appointment;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.Role;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.pet.Species;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class AppointmentControllerTest {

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
	private EmployeeRepository employeeRepository;

	private static String uniquePhone() {
		return "+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L);
	}

	private Owner saveOwner() {
		return ownerRepository.save(new Owner("Appointment Owner", uniquePhone(), null));
	}

	private Pet savePet(Owner owner) {
		return petRepository.save(new Pet(owner, "Appointment Pet", Species.DOG));
	}

	private Pet savePet() {
		return savePet(saveOwner());
	}

	private Appointment saveAppointment(Pet pet, Employee vet, LocalDateTime dateTime, AppointmentStatus status) {
		Appointment appointment = new Appointment(dateTime, pet, vet, testUsers.createAdmin(), "Checkup");
		appointment.setStatus(status);
		return appointmentRepository.save(appointment);
	}

	private Appointment saveAppointment(Pet pet, Employee vet) {
		return saveAppointment(pet, vet, LocalDateTime.of(2030, 1, 15, 10, 0), AppointmentStatus.BOOKED);
	}

	private static String createBody(Object petId, Object vetId, String dateTime, String complaint) {
		StringBuilder body = new StringBuilder("{");
		if (petId != null) {
			body.append("\"petId\":").append(petId).append(",");
		}
		if (vetId != null) {
			body.append("\"vetId\":").append(vetId).append(",");
		}
		if (dateTime != null) {
			body.append("\"dateTime\":\"").append(dateTime).append("\",");
		}
		if (complaint != null) {
			body.append("\"complaint\":\"").append(complaint).append("\",");
		}
		if (body.charAt(body.length() - 1) == ',') {
			body.setLength(body.length() - 1);
		}
		return body.append("}").toString();
	}

	private ResultActions create(String bearer, String body) throws Exception {
		return mockMvc.perform(post("/api/appointments").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions getOne(String bearer, Long id) throws Exception {
		return mockMvc.perform(get("/api/appointments/" + id).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private ResultActions list(String bearer, String... params) throws Exception {
		var request = get("/api/appointments").param("size", "100").header(HttpHeaders.AUTHORIZATION, bearer);
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mockMvc.perform(request);
	}

	private ResultActions patchNotes(String bearer, Long id, String body) throws Exception {
		return mockMvc.perform(patch("/api/appointments/" + id + "/clinical-notes")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	@Test
	void adminCreatesBookedAppointmentWithPetVetAndResponsibleAdmin() throws Exception {
		Employee admin = testUsers.createAdmin();
		Employee vet = testUsers.createVet();
		Owner owner = saveOwner();
		Pet pet = savePet(owner);

		create(testUsers.bearer(admin), createBody(pet.getId(), vet.getId(), "2030-05-01T09:30:00", "Limping"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.dateTime").value("2030-05-01T09:30:00"))
				.andExpect(jsonPath("$.complaint").value("Limping"))
				.andExpect(jsonPath("$.pet.id").value(pet.getId()))
				.andExpect(jsonPath("$.pet.name").value("Appointment Pet"))
				.andExpect(jsonPath("$.owner.id").value(owner.getId()))
				.andExpect(jsonPath("$.owner.fullName").value("Appointment Owner"))
				.andExpect(jsonPath("$.vet.id").value(vet.getId()))
				.andExpect(jsonPath("$.vet.fullName").value(vet.getFullName()))
				.andExpect(jsonPath("$.responsibleAdminId").value(admin.getId()))
				.andExpect(jsonPath("$.total").value(closeTo(0.0, 0.0001)))
				.andExpect(jsonPath("$.balance").value(closeTo(0.0, 0.0001)));
	}

	@Test
	void returns403WhenVetCreatesAppointment() throws Exception {
		Employee vet = testUsers.createVet();
		Pet pet = savePet();

		create(testUsers.bearer(vet), createBody(pet.getId(), vet.getId(), "2030-05-01T09:30:00", "Limping"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));
	}

	@Test
	void returns401WhenCreatingWithoutToken() throws Exception {
		mockMvc.perform(post("/api/appointments").contentType(MediaType.APPLICATION_JSON)
				.content(createBody(1, 1, "2030-05-01T09:30:00", "Limping")))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void returns400WhenRequiredFieldsAreMissing() throws Exception {
		create(testUsers.adminBearer(), "{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.details[*].field", containsInAnyOrder("petId", "vetId", "dateTime", "complaint")));
	}

	@Test
	void returns400WhenComplaintIsBlank() throws Exception {
		Employee vet = testUsers.createVet();
		Pet pet = savePet();

		create(testUsers.adminBearer(), createBody(pet.getId(), vet.getId(), "2030-05-01T09:30:00", "   "))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].field").value("complaint"));
	}

	@Test
	void returns404WhenPetDoesNotExist() throws Exception {
		Employee vet = testUsers.createVet();

		create(testUsers.adminBearer(), createBody(999_999_999L, vet.getId(), "2030-05-01T09:30:00", "Limping"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void returns409WhenPetIsSoftDeleted() throws Exception {
		Employee vet = testUsers.createVet();
		Pet pet = savePet();
		pet.markDeleted();
		petRepository.save(pet);

		create(testUsers.adminBearer(), createBody(pet.getId(), vet.getId(), "2030-05-01T09:30:00", "Limping"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409));
	}

	@Test
	void returns409WhenOwnerOfActivePetIsSoftDeleted() throws Exception {
		Employee vet = testUsers.createVet();
		Owner owner = saveOwner();
		Pet pet = savePet(owner);
		owner.markDeleted();
		ownerRepository.save(owner);

		create(testUsers.adminBearer(), createBody(pet.getId(), vet.getId(), "2030-05-01T09:30:00", "Limping"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409));
	}

	@Test
	void returns404WhenVetDoesNotExist() throws Exception {
		Pet pet = savePet();

		create(testUsers.adminBearer(), createBody(pet.getId(), 999_999_999L, "2030-05-01T09:30:00", "Limping"))
				.andExpect(status().isNotFound());
	}

	@Test
	void returns400WhenVetIsInactive() throws Exception {
		Employee inactiveVet = testUsers.create(Role.VET, false);
		Pet pet = savePet();

		create(testUsers.adminBearer(), createBody(pet.getId(), inactiveVet.getId(), "2030-05-01T09:30:00", "Limping"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
	}

	@Test
	void returns400WhenAssignedEmployeeIsNotAVet() throws Exception {
		Employee otherAdmin = testUsers.createAdmin();
		Pet pet = savePet();

		create(testUsers.adminBearer(), createBody(pet.getId(), otherAdmin.getId(), "2030-05-01T09:30:00", "Limping"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
	}

	@Test
	void vetGets403OnAnotherVetsAppointmentAnd200OnOwn() throws Exception {
		Employee vetA = testUsers.createVet();
		Employee vetB = testUsers.createVet();
		Appointment ofB = saveAppointment(savePet(), vetB);
		Appointment ofA = saveAppointment(savePet(), vetA);

		getOne(testUsers.bearer(vetA), ofB.getId()).andExpect(status().isForbidden());
		getOne(testUsers.bearer(vetA), ofA.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(ofA.getId()));
	}

	@Test
	void adminReadsAnyAppointment() throws Exception {
		Appointment appointment = saveAppointment(savePet(), testUsers.createVet());

		getOne(testUsers.adminBearer(), appointment.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.total").value(closeTo(0.0, 0.0001)))
				.andExpect(jsonPath("$.balance").value(closeTo(0.0, 0.0001)));
	}

	@Test
	void returns404WhenAppointmentDoesNotExist() throws Exception {
		getOne(testUsers.adminBearer(), 999_999_999L).andExpect(status().isNotFound());
	}

	@Test
	void vetListNeverContainsAnotherVetsAppointments() throws Exception {
		Employee vetA = testUsers.createVet();
		Employee vetB = testUsers.createVet();
		Appointment ofA = saveAppointment(savePet(), vetA);
		Appointment ofB = saveAppointment(savePet(), vetB);

		list(testUsers.bearer(vetA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", contains(ofA.getId().intValue())))
				.andExpect(jsonPath("$.content[*].id", not(hasItem(ofB.getId().intValue()))));
		list(testUsers.bearer(vetA), "vetId", vetB.getId().toString())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0))
				.andExpect(jsonPath("$.page.totalElements").value(0));
		list(testUsers.bearer(vetA), "vetId", vetA.getId().toString())
				.andExpect(jsonPath("$.content[*].id", contains(ofA.getId().intValue())));
	}

	@Test
	void adminListSeesAppointmentsOfEveryVet() throws Exception {
		Appointment ofA = saveAppointment(savePet(), testUsers.createVet());
		Appointment ofB = saveAppointment(savePet(), testUsers.createVet());

		list(testUsers.adminBearer(), "sort", "id,desc")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem(ofA.getId().intValue())))
				.andExpect(jsonPath("$.content[*].id", hasItem(ofB.getId().intValue())));
	}

	@Test
	void listFiltersByDateRange() throws Exception {
		Employee vet = testUsers.createVet();
		Pet pet = savePet();
		Appointment early = saveAppointment(pet, vet, LocalDateTime.of(2091, 3, 1, 9, 0), AppointmentStatus.BOOKED);
		Appointment middle = saveAppointment(pet, vet, LocalDateTime.of(2091, 3, 10, 9, 0), AppointmentStatus.BOOKED);
		Appointment late = saveAppointment(pet, vet, LocalDateTime.of(2091, 3, 20, 9, 0), AppointmentStatus.BOOKED);

		list(testUsers.adminBearer(), "from", "2091-03-05T00:00:00", "to", "2091-03-25T23:59:59")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(middle.getId().intValue(), late.getId().intValue())));
		list(testUsers.adminBearer(), "from", "2091-03-01T00:00:00", "to", "2091-03-12T00:00:00")
				.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(early.getId().intValue(), middle.getId().intValue())));
		list(testUsers.adminBearer(), "from", "2091-03-15T00:00:00")
				.andExpect(jsonPath("$.content[*].id", contains(late.getId().intValue())));
	}

	@Test
	void listFiltersByVet() throws Exception {
		Employee vetA = testUsers.createVet();
		Employee vetB = testUsers.createVet();
		Appointment ofA = saveAppointment(savePet(), vetA);
		saveAppointment(savePet(), vetB);

		list(testUsers.adminBearer(), "vetId", vetA.getId().toString())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", contains(ofA.getId().intValue())))
				.andExpect(jsonPath("$.content[*].vet.id", everyItem(org.hamcrest.Matchers.is(vetA.getId().intValue()))));
	}

	@Test
	void listFiltersByPet() throws Exception {
		Employee vet = testUsers.createVet();
		Pet pet = savePet();
		Appointment first = saveAppointment(pet, vet);
		Appointment second = saveAppointment(pet, vet);
		saveAppointment(savePet(), vet);

		list(testUsers.adminBearer(), "petId", pet.getId().toString())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", containsInAnyOrder(first.getId().intValue(), second.getId().intValue())))
				.andExpect(jsonPath("$.content[*].pet.id", everyItem(org.hamcrest.Matchers.is(pet.getId().intValue()))));
	}

	@Test
	void listFiltersByStatus() throws Exception {
		Employee vet = testUsers.createVet();
		Appointment booked = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 2, 1, 9, 0), AppointmentStatus.BOOKED);
		Appointment cancelled = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 2, 1, 9, 0),
				AppointmentStatus.CANCELLED);

		list(testUsers.adminBearer(), "vetId", vet.getId().toString(), "status", "CANCELLED")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", contains(cancelled.getId().intValue())))
				.andExpect(jsonPath("$.content[*].id", not(hasItem(booked.getId().intValue()))));
	}

	@Test
	void returns400WhenStatusFilterIsUnknown() throws Exception {
		list(testUsers.adminBearer(), "status", "NOPE").andExpect(status().isBadRequest());
	}

	@Test
	void listIsSortedByDateTimeDescendingByDefault() throws Exception {
		Employee vet = testUsers.createVet();
		Pet pet = savePet();
		Appointment older = saveAppointment(pet, vet, LocalDateTime.of(2030, 1, 1, 9, 0), AppointmentStatus.BOOKED);
		Appointment newer = saveAppointment(pet, vet, LocalDateTime.of(2030, 6, 1, 9, 0), AppointmentStatus.BOOKED);

		list(testUsers.adminBearer(), "petId", pet.getId().toString())
				.andExpect(jsonPath("$.content[*].id", contains(newer.getId().intValue(), older.getId().intValue())));
	}

	@Test
	void readReturnsPetAndOwnerSummariesAfterPetIsSoftDeleted() throws Exception {
		Owner owner = saveOwner();
		Pet pet = savePet(owner);
		Appointment appointment = saveAppointment(pet, testUsers.createVet());
		pet.markDeleted();
		petRepository.save(pet);

		getOne(testUsers.adminBearer(), appointment.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pet.id").value(pet.getId()))
				.andExpect(jsonPath("$.pet.name").value("Appointment Pet"))
				.andExpect(jsonPath("$.pet.deleted").value(true))
				.andExpect(jsonPath("$.owner.id").value(owner.getId()))
				.andExpect(jsonPath("$.owner.fullName").value("Appointment Owner"))
				.andExpect(jsonPath("$.owner.deleted").value(false));
	}

	@Test
	void readReturnsPetAndOwnerSummariesAfterOwnerIsSoftDeleted() throws Exception {
		Owner owner = saveOwner();
		Pet pet = savePet(owner);
		Appointment appointment = saveAppointment(pet, testUsers.createVet());
		owner.markDeleted();
		ownerRepository.save(owner);

		getOne(testUsers.adminBearer(), appointment.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pet.id").value(pet.getId()))
				.andExpect(jsonPath("$.pet.name").value("Appointment Pet"))
				.andExpect(jsonPath("$.owner.id").value(owner.getId()))
				.andExpect(jsonPath("$.owner.fullName").value("Appointment Owner"))
				.andExpect(jsonPath("$.owner.deleted").value(true));
		list(testUsers.adminBearer(), "petId", pet.getId().toString())
				.andExpect(jsonPath("$.content[0].owner.deleted").value(true));
	}

	@Test
	void assignedVetUpdatesClinicalNotesWhileCheckedIn() throws Exception {
		Employee vet = testUsers.createVet();
		Appointment appointment = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 1, 15, 10, 0),
				AppointmentStatus.CHECKED_IN);

		patchNotes(testUsers.bearer(vet), appointment.getId(),
				"{\"anamnesis\":\"Limping for 3 days\",\"diagnosis\":\"Sprain\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.anamnesis").value("Limping for 3 days"))
				.andExpect(jsonPath("$.diagnosis").value("Sprain"))
				.andExpect(jsonPath("$.examinationNotes").doesNotExist());

		patchNotes(testUsers.bearer(vet), appointment.getId(), "{\"examinationNotes\":\"Swollen paw\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.anamnesis").value("Limping for 3 days"))
				.andExpect(jsonPath("$.examinationNotes").value("Swollen paw"));
	}

	@Test
	void vetUpdatesClinicalNotesInProgressAndOnHold() throws Exception {
		Employee vet = testUsers.createVet();
		Appointment inProgress = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 1, 15, 10, 0),
				AppointmentStatus.IN_PROGRESS);
		Appointment onHold = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 1, 15, 10, 0),
				AppointmentStatus.ON_HOLD);

		patchNotes(testUsers.bearer(vet), inProgress.getId(), "{\"diagnosis\":\"A\"}").andExpect(status().isOk());
		patchNotes(testUsers.bearer(vet), onHold.getId(), "{\"diagnosis\":\"B\"}").andExpect(status().isOk());
	}

	@Test
	void returns409WhenClinicalNotesAreEditedInANonEditableStatus() throws Exception {
		Employee vet = testUsers.createVet();
		for (AppointmentStatus blocked : new AppointmentStatus[] { AppointmentStatus.BOOKED, AppointmentStatus.READY,
				AppointmentStatus.PAID, AppointmentStatus.CLOSED, AppointmentStatus.CANCELLED }) {
			Appointment appointment = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 1, 15, 10, 0), blocked);

			patchNotes(testUsers.bearer(vet), appointment.getId(), "{\"diagnosis\":\"X\"}")
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.status").value(409));
		}
	}

	@Test
	void returns403WhenAdminOrAnotherVetEditsClinicalNotes() throws Exception {
		Employee vet = testUsers.createVet();
		Appointment appointment = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 1, 15, 10, 0),
				AppointmentStatus.IN_PROGRESS);

		patchNotes(testUsers.adminBearer(), appointment.getId(), "{\"diagnosis\":\"X\"}")
				.andExpect(status().isForbidden());
		patchNotes(testUsers.vetBearer(), appointment.getId(), "{\"diagnosis\":\"X\"}")
				.andExpect(status().isForbidden());
	}

	@Test
	void returns404WhenEditingClinicalNotesOfMissingAppointment() throws Exception {
		patchNotes(testUsers.vetBearer(), 999_999_999L, "{\"diagnosis\":\"X\"}").andExpect(status().isNotFound());
	}

	@Test
	void returns400WhenClinicalNotesBodyHasNoField() throws Exception {
		Employee vet = testUsers.createVet();
		Appointment appointment = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 1, 15, 10, 0),
				AppointmentStatus.IN_PROGRESS);

		patchNotes(testUsers.bearer(vet), appointment.getId(), "{}").andExpect(status().isBadRequest());
	}

	@Test
	void returns404ForAnEmptyClinicalNotesBodyOnAMissingAppointment() throws Exception {
		patchNotes(testUsers.vetBearer(), 999_999_999L, "{}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void returns403ForAnEmptyClinicalNotesBodyFromAVetWhoIsNotAssigned() throws Exception {
		Appointment appointment = saveAppointment(savePet(), testUsers.createVet(),
				LocalDateTime.of(2030, 1, 15, 10, 0), AppointmentStatus.IN_PROGRESS);

		patchNotes(testUsers.vetBearer(), appointment.getId(), "{}")
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));
	}

	@Test
	void returns403BeforeReportingANonEditableStatusToAVetWhoIsNotAssigned() throws Exception {
		Appointment appointment = saveAppointment(savePet(), testUsers.createVet());

		patchNotes(testUsers.vetBearer(), appointment.getId(), "{\"diagnosis\":\"X\"}")
				.andExpect(status().isForbidden());
	}

	@Test
	void returns400ForAnEmptyClinicalNotesBodyFromTheAssignedVetInEveryEditableStatus() throws Exception {
		Employee vet = testUsers.createVet();
		for (AppointmentStatus editable : new AppointmentStatus[] { AppointmentStatus.CHECKED_IN,
				AppointmentStatus.IN_PROGRESS, AppointmentStatus.ON_HOLD }) {
			Appointment appointment = saveAppointment(savePet(), vet, LocalDateTime.of(2030, 1, 15, 10, 0), editable);

			patchNotes(testUsers.bearer(vet), appointment.getId(), "{}")
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.status").value(400));
		}
	}

	@Test
	void returns400BeforeReportingANonEditableStatusForAnEmptyClinicalNotesBody() throws Exception {
		Employee vet = testUsers.createVet();
		Appointment appointment = saveAppointment(savePet(), vet);

		patchNotes(testUsers.bearer(vet), appointment.getId(), "{}").andExpect(status().isBadRequest());
	}

	@Test
	void returns409ForAValidClinicalNotesBodyInBookedStatus() throws Exception {
		Employee vet = testUsers.createVet();
		Appointment appointment = saveAppointment(savePet(), vet);

		patchNotes(testUsers.bearer(vet), appointment.getId(), "{\"diagnosis\":\"X\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409));
	}

	@Test
	void appointmentsOfDeactivatedVetStayReadable() throws Exception {
		Employee vet = testUsers.createVet();
		Appointment appointment = saveAppointment(savePet(), vet);
		vet.setActive(false);
		employeeRepository.save(vet);

		getOne(testUsers.adminBearer(), appointment.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.vet.id").value(vet.getId()));
	}
}
