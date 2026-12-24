package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import com.tomas.vetclinic.employee.Employee;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Integration tests of {@code POST /api/appointments/{id}/transitions}: the HTTP mapping, the access rule, the audit
 * entries and the guarantee that a rejected transition changes nothing. The transition rules themselves are tested in
 * the state machine unit tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AppointmentTransitionTest {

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
	private JdbcTemplate jdbcTemplate;

	private Employee adminUser;

	private Employee vetUser;

	private Owner owner;

	private Pet pet;

	private String adminToken() {
		return testUsers.bearer(adminUser);
	}

	private String vetToken() {
		return testUsers.bearer(vetUser);
	}

	/** Seeds an appointment of a fresh admin, vet, owner and pet, in the given status, directly in the database. */
	private Appointment seed(AppointmentStatus status) {
		adminUser = testUsers.createAdmin();
		vetUser = testUsers.createVet();
		owner = ownerRepository.save(new Owner("Transition Owner",
				"+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L), null));
		pet = petRepository.save(new Pet(owner, "Transition Pet", Species.CAT));
		Appointment appointment = new Appointment(LocalDateTime.of(2030, 3, 1, 9, 0), pet, vetUser, adminUser,
				"Checkup");
		appointment.setStatus(status);
		return appointmentRepository.save(appointment);
	}

	private ResultActions transition(String bearer, Long id, String body) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions transition(String bearer, Long id, AppointmentStatus target, String reason) throws Exception {
		String body = reason == null ? "{\"targetStatus\":\"" + target + "\"}"
				: "{\"targetStatus\":\"" + target + "\",\"reason\":\"" + reason + "\"}";
		return transition(bearer, id, body);
	}

	private ResultActions transition(String bearer, Long id, AppointmentStatus target) throws Exception {
		return transition(bearer, id, target, null);
	}

	private AppointmentStatus statusOf(Long id) {
		return AppointmentStatus.valueOf(
				jdbcTemplate.queryForObject("select status from appointments where id = ?", String.class, id));
	}

	private List<Map<String, Object>> auditRows(Long id) {
		return jdbcTemplate.queryForList("select action, old_value, new_value, employee_id from audit_logs "
				+ "where entity_type = 'APPOINTMENT' and entity_id = ? order by id", id);
	}

	private void assertNothingChanged(Long id, AppointmentStatus expectedStatus) {
		assertThat(statusOf(id)).isEqualTo(expectedStatus);
		assertThat(auditRows(id)).isEmpty();
	}

	private void setDiagnosis(Long id, String diagnosis) throws Exception {
		mockMvc.perform(patch("/api/appointments/" + id + "/clinical-notes")
				.header(HttpHeaders.AUTHORIZATION, vetToken()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"diagnosis\":\"" + diagnosis + "\"}")).andExpect(status().isOk());
	}

	@Test
	void walksTheWholeLifecycleWithOneAuditRowPerStepAndTheActingEmployee() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);
		Long id = appointment.getId();
		assertThat(auditRows(id)).as("no audit row for the creation").isEmpty();

		transition(adminToken(), id, AppointmentStatus.CHECKED_IN).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.status").value("CHECKED_IN"))
				.andExpect(jsonPath("$.version").value(1));
		transition(vetToken(), id, AppointmentStatus.IN_PROGRESS).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"));
		transition(vetToken(), id, AppointmentStatus.ON_HOLD, "Waiting for lab results").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ON_HOLD"));
		transition(vetToken(), id, AppointmentStatus.IN_PROGRESS).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"));
		setDiagnosis(id, "Sprained paw");
		transition(vetToken(), id, AppointmentStatus.READY).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("READY"))
				.andExpect(jsonPath("$.diagnosis").value("Sprained paw"));
		transition(adminToken(), id, AppointmentStatus.PAID).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID"));
		transition(adminToken(), id, AppointmentStatus.CLOSED).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CLOSED"));

		assertThat(statusOf(id)).isEqualTo(AppointmentStatus.CLOSED);
		List<Map<String, Object>> rows = auditRows(id);
		assertThat(rows).hasSize(7);
		assertThat(rows).extracting(row -> row.get("ACTION")).containsOnly("STATUS_CHANGE");
		assertThat(rows).extracting(row -> row.get("OLD_VALUE")).containsExactly("BOOKED", "CHECKED_IN",
				"IN_PROGRESS", "ON_HOLD", "IN_PROGRESS", "READY", "PAID");
		assertThat(rows).extracting(row -> row.get("NEW_VALUE")).containsExactly("CHECKED_IN", "IN_PROGRESS",
				"ON_HOLD (reason: Waiting for lab results)", "IN_PROGRESS", "READY", "PAID", "CLOSED");
		assertThat(rows).extracting(row -> row.get("EMPLOYEE_ID")).containsExactly(adminUser.getId(), vetUser.getId(),
				vetUser.getId(), vetUser.getId(), vetUser.getId(), adminUser.getId(), adminUser.getId());
	}

	@Test
	void cancelsFromBookedWithAReasonAndStoresIt() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);
		Long id = appointment.getId();

		transition(adminToken(), id, AppointmentStatus.CANCELLED, "  Owner moved abroad  ")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancellationReason").value("Owner moved abroad"));

		assertThat(appointmentRepository.findById(id).orElseThrow().getCancellationReason())
				.isEqualTo("Owner moved abroad");
		List<Map<String, Object>> rows = auditRows(id);
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0)).containsEntry("ACTION", "STATUS_CHANGE")
				.containsEntry("OLD_VALUE", "BOOKED")
				.containsEntry("NEW_VALUE", "CANCELLED (reason: Owner moved abroad)")
				.containsEntry("EMPLOYEE_ID", adminUser.getId());
	}

	@Test
	void cancelsFromCheckedInWithAReasonAndStoresIt() throws Exception {
		Appointment appointment = seed(AppointmentStatus.CHECKED_IN);
		Long id = appointment.getId();

		transition(adminToken(), id, AppointmentStatus.CANCELLED, "Pet ran away").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancellationReason").value("Pet ran away"));

		assertThat(statusOf(id)).isEqualTo(AppointmentStatus.CANCELLED);
		assertThat(auditRows(id)).hasSize(1);
	}

	@Test
	void returns409WhenCancellingWithoutAReason() throws Exception {
		Appointment booked = seed(AppointmentStatus.BOOKED);
		transition(adminToken(), booked.getId(), AppointmentStatus.CANCELLED).andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value(containsString("a reason is required")));
		assertNothingChanged(booked.getId(), AppointmentStatus.BOOKED);

		Appointment checkedIn = seed(AppointmentStatus.CHECKED_IN);
		transition(adminToken(), checkedIn.getId(), AppointmentStatus.CANCELLED, "   ")
				.andExpect(status().isConflict());
		assertNothingChanged(checkedIn.getId(), AppointmentStatus.CHECKED_IN);
		assertThat(appointmentRepository.findById(checkedIn.getId()).orElseThrow().getCancellationReason()).isNull();
	}

	@Test
	void returns409WhenAVetChecksTheAppointmentIn() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);

		transition(vetToken(), appointment.getId(), AppointmentStatus.CHECKED_IN).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("role VET is not allowed")));

		assertNothingChanged(appointment.getId(), AppointmentStatus.BOOKED);
	}

	@Test
	void returns409WhenAnAdminStartsTheAppointment() throws Exception {
		Appointment appointment = seed(AppointmentStatus.CHECKED_IN);

		transition(adminToken(), appointment.getId(), AppointmentStatus.IN_PROGRESS)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("role ADMIN is not allowed")));

		assertNothingChanged(appointment.getId(), AppointmentStatus.CHECKED_IN);
	}

	@Test
	void returns403WhenAnotherVetStartsTheAppointment() throws Exception {
		Appointment appointment = seed(AppointmentStatus.CHECKED_IN);
		String otherVet = testUsers.vetBearer();

		transition(otherVet, appointment.getId(), AppointmentStatus.IN_PROGRESS).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));

		assertNothingChanged(appointment.getId(), AppointmentStatus.CHECKED_IN);
	}

	@Test
	void returns403ForAnotherVetBeforeTheStateMachineJudgesTheTransition() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);
		String otherVet = testUsers.vetBearer();

		transition(otherVet, appointment.getId(), AppointmentStatus.CHECKED_IN).andExpect(status().isForbidden());
		transition(otherVet, appointment.getId(), AppointmentStatus.CLOSED, "x").andExpect(status().isForbidden());

		assertNothingChanged(appointment.getId(), AppointmentStatus.BOOKED);
	}

	@Test
	void returns409WhenReadyWithAnEmptyDiagnosis() throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);

		transition(vetToken(), appointment.getId(), AppointmentStatus.READY).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("a diagnosis is required")));

		assertNothingChanged(appointment.getId(), AppointmentStatus.IN_PROGRESS);
	}

	@Test
	void returns409WhenReadyWithABlankDiagnosis() throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);
		appointment.setDiagnosis("   ");
		appointmentRepository.save(appointment);

		transition(vetToken(), appointment.getId(), AppointmentStatus.READY).andExpect(status().isConflict());

		assertThat(statusOf(appointment.getId())).isEqualTo(AppointmentStatus.IN_PROGRESS);
	}

	@Test
	void returns409WhenCheckingInAnAppointmentOfASoftDeletedPet() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);
		pet.markDeleted();
		petRepository.save(pet);

		transition(adminToken(), appointment.getId(), AppointmentStatus.CHECKED_IN).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("the pet must not be deleted")));

		assertNothingChanged(appointment.getId(), AppointmentStatus.BOOKED);
	}

	@Test
	void returns409WhenCheckingInAnAppointmentOfASoftDeletedOwner() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);
		owner.markDeleted();
		ownerRepository.save(owner);

		transition(adminToken(), appointment.getId(), AppointmentStatus.CHECKED_IN).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("the owner must not be deleted")));

		assertNothingChanged(appointment.getId(), AppointmentStatus.BOOKED);
	}

	@Test
	void adminRollsBackReadyToInProgressWithAReasonAndAuditsItAsARollback() throws Exception {
		Appointment appointment = seed(AppointmentStatus.READY);
		Long id = appointment.getId();

		transition(adminToken(), id, AppointmentStatus.IN_PROGRESS, "Diagnosis was wrong").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
				.andExpect(jsonPath("$.cancellationReason").doesNotExist());

		List<Map<String, Object>> rows = auditRows(id);
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0)).containsEntry("ACTION", "STATUS_ROLLBACK")
				.containsEntry("OLD_VALUE", "READY")
				.containsEntry("NEW_VALUE", "IN_PROGRESS (reason: Diagnosis was wrong)")
				.containsEntry("EMPLOYEE_ID", adminUser.getId());
	}

	@Test
	void adminRollsBackEveryRollbackEdgeAsARollback() throws Exception {
		AppointmentStatus[][] edges = { { AppointmentStatus.CHECKED_IN, AppointmentStatus.BOOKED },
				{ AppointmentStatus.IN_PROGRESS, AppointmentStatus.CHECKED_IN },
				{ AppointmentStatus.ON_HOLD, AppointmentStatus.IN_PROGRESS },
				{ AppointmentStatus.PAID, AppointmentStatus.READY } };
		for (AppointmentStatus[] edge : edges) {
			Appointment appointment = seed(edge[0]);

			transition(adminToken(), appointment.getId(), edge[1], "Entered by mistake").andExpect(status().isOk());

			assertThat(statusOf(appointment.getId())).isEqualTo(edge[1]);
			assertThat(auditRows(appointment.getId())).hasSize(1).first()
					.satisfies(row -> assertThat(row.get("ACTION")).isEqualTo("STATUS_ROLLBACK"));
		}
	}

	@Test
	void returns409WhenAnAdminRollsBackWithoutAReason() throws Exception {
		Appointment appointment = seed(AppointmentStatus.READY);

		transition(adminToken(), appointment.getId(), AppointmentStatus.IN_PROGRESS)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("a reason is required")));
		transition(adminToken(), appointment.getId(), AppointmentStatus.IN_PROGRESS, "  ")
				.andExpect(status().isConflict());

		assertNothingChanged(appointment.getId(), AppointmentStatus.READY);
	}

	@Test
	void returns409WhenTheAssignedVetAttemptsARollback() throws Exception {
		Appointment appointment = seed(AppointmentStatus.READY);

		transition(vetToken(), appointment.getId(), AppointmentStatus.IN_PROGRESS, "Please undo")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("role VET is not allowed")));

		assertNothingChanged(appointment.getId(), AppointmentStatus.READY);
	}

	@Test
	void returns403WhenAnotherVetAttemptsARollback() throws Exception {
		Appointment appointment = seed(AppointmentStatus.READY);

		transition(testUsers.vetBearer(), appointment.getId(), AppointmentStatus.IN_PROGRESS, "Please undo")
				.andExpect(status().isForbidden());

		assertNothingChanged(appointment.getId(), AppointmentStatus.READY);
	}

	@Test
	void returns409WhenRollingBackOutOfClosedOrCancelled() throws Exception {
		Appointment closed = seed(AppointmentStatus.CLOSED);
		transition(adminToken(), closed.getId(), AppointmentStatus.PAID, "Undo").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("CLOSED is a terminal status")));
		assertNothingChanged(closed.getId(), AppointmentStatus.CLOSED);

		Appointment cancelled = seed(AppointmentStatus.CANCELLED);
		transition(adminToken(), cancelled.getId(), AppointmentStatus.BOOKED, "Undo").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("CANCELLED is a terminal status")));
		assertNothingChanged(cancelled.getId(), AppointmentStatus.CANCELLED);
	}

	@Test
	void theAssignedVetResumesAnOnHoldAppointmentAsAForwardChange() throws Exception {
		Appointment appointment = seed(AppointmentStatus.ON_HOLD);

		transition(vetToken(), appointment.getId(), AppointmentStatus.IN_PROGRESS).andExpect(status().isOk());

		assertThat(auditRows(appointment.getId())).hasSize(1).first()
				.satisfies(row -> assertThat(row.get("ACTION")).isEqualTo("STATUS_CHANGE"));
	}

	@Test
	void returns409ForASelfTransitionAndForASkippedStatus() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);

		transition(adminToken(), appointment.getId(), AppointmentStatus.BOOKED).andExpect(status().isConflict());
		transition(adminToken(), appointment.getId(), AppointmentStatus.READY).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Cannot move appointment from BOOKED to READY: "
						+ "the transition is not allowed"));

		assertNothingChanged(appointment.getId(), AppointmentStatus.BOOKED);
	}

	@Test
	void returns400WhenTheTargetStatusIsMissingOrUnknown() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);

		transition(adminToken(), appointment.getId(), "{}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].field").value("targetStatus"));
		transition(adminToken(), appointment.getId(), "{\"targetStatus\":\"FLYING\"}")
				.andExpect(status().isBadRequest());
		transition(adminToken(), appointment.getId(), "not json").andExpect(status().isBadRequest());

		assertNothingChanged(appointment.getId(), AppointmentStatus.BOOKED);
	}

	@Test
	void returns400WhenTheReasonIsLongerThanTheAuditColumnAllows() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);

		transition(adminToken(), appointment.getId(), AppointmentStatus.CANCELLED, "x".repeat(1001))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].field").value("reason"));
		transition(adminToken(), appointment.getId(), AppointmentStatus.CANCELLED, "x".repeat(1000))
				.andExpect(status().isOk());

		assertThat(auditRows(appointment.getId())).hasSize(1);
	}

	@Test
	void returns404WhenTheAppointmentDoesNotExist() throws Exception {
		seed(AppointmentStatus.BOOKED);

		transition(adminToken(), 999_999_999L, AppointmentStatus.CHECKED_IN).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void returns401WithoutAToken() throws Exception {
		Appointment appointment = seed(AppointmentStatus.BOOKED);

		mockMvc.perform(post("/api/appointments/" + appointment.getId() + "/transitions")
				.contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"CHECKED_IN\"}"))
				.andExpect(status().isUnauthorized());

		assertNothingChanged(appointment.getId(), AppointmentStatus.BOOKED);
	}
}
