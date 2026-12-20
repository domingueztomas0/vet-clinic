package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class AppointmentTransitionIntegrationTest {

	private static final AtomicLong PHONE_SEQUENCE = new AtomicLong(910_000_000L);
	private static final LocalDateTime BASE = LocalDateTime.of(2032, 5, 4, 10, 0);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private PetRepository petRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private Clock clock;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void fullHappyPathSucceedsWithTheRightRoleAndWritesExactlyOneAuditRowPerStep() throws Exception {
		Employee admin = testUsers.createAdmin();
		Employee vet = testUsers.createVet();
		String adminBearer = testUsers.bearer(admin);
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(adminBearer, createPet("Rex"), vet);
		assertThat(auditRows(id)).as("no audit row for the creation").isEmpty();

		transition(adminBearer, id, "CHECKED_IN", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CHECKED_IN"));
		transition(vetBearer, id, "IN_PROGRESS", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"));
		transition(vetBearer, id, "ON_HOLD", "Waiting for lab results").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ON_HOLD"));
		transition(vetBearer, id, "IN_PROGRESS", null).andExpect(status().isOk());
		patchDiagnosis(vetBearer, id, "Sprained paw").andExpect(status().isOk());
		transition(vetBearer, id, "READY", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("READY"))
				.andExpect(jsonPath("$.diagnosis").value("Sprained paw"));
		transition(adminBearer, id, "PAID", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID"));
		transition(adminBearer, id, "CLOSED", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CLOSED"));

		List<AuditLog> rows = auditRows(id);
		assertThat(rows).hasSize(7);
		assertThat(rows).extracting(AuditLog::getEmployeeId).containsExactly(
				admin.getId(), vet.getId(), vet.getId(), vet.getId(), vet.getId(), admin.getId(), admin.getId());
		assertThat(rows).extracting(AuditLog::getAction).containsOnly(AuditAction.STATUS_CHANGE);
		assertThat(rows).extracting(AuditLog::getOldValue).containsExactly("status=BOOKED", "status=CHECKED_IN",
				"status=IN_PROGRESS", "status=ON_HOLD", "status=IN_PROGRESS", "status=READY", "status=PAID");
		assertThat(rows).extracting(AuditLog::getNewValue).containsExactly("status=CHECKED_IN", "status=IN_PROGRESS",
				"status=ON_HOLD; reason=Waiting for lab results", "status=IN_PROGRESS", "status=READY",
				"status=PAID", "status=CLOSED");
		assertThat(rows).extracting(AuditLog::getTimestamp).doesNotContainNull();
		assertThat(rows).extracting(AuditLog::getEntityType).containsOnly("APPOINTMENT");
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "BOOKED", "CHECKED_IN" })
	void cancelsFromBookedAndCheckedInWithAReasonAndStoresIt(AppointmentStatus from) throws Exception {
		Employee admin = testUsers.createAdmin();
		Employee vet = testUsers.createVet();
		String adminBearer = testUsers.bearer(admin);
		long id = createAppointment(adminBearer, createPet("Rex"), vet);
		setStatus(id, from);

		transition(adminBearer, id, "CANCELLED", "  Owner moved away ").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancellationReason").value("Owner moved away"));

		assertThat(statusOf(id)).isEqualTo(AppointmentStatus.CANCELLED);
		assertThat(jdbcTemplate.queryForObject("select cancellation_reason from appointments where id = ?",
				String.class, id)).isEqualTo("Owner moved away");
		List<AuditLog> rows = auditRows(id);
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0).getAction()).isEqualTo(AuditAction.STATUS_CHANGE);
		assertThat(rows.get(0).getOldValue()).isEqualTo("status=" + from);
		assertThat(rows.get(0).getNewValue()).isEqualTo("status=CANCELLED; reason=Owner moved away");
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "BOOKED", "CHECKED_IN" })
	void returns409WhenCancellingWithoutAReason(AppointmentStatus from) throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(adminBearer, createPet("Rex"), testUsers.createVet());
		setStatus(id, from);

		transition(adminBearer, id, "CANCELLED", null).andExpect(status().isConflict());
		transition(adminBearer, id, "CANCELLED", "   ").andExpect(status().isConflict());

		assertUnchanged(id, from, 0);
	}

	@Test
	void returns409ForAVetCheckingInAndAnAdminStartingTheVisit() throws Exception {
		String adminBearer = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(adminBearer, createPet("Rex"), vet);

		transition(vetBearer, id, "CHECKED_IN", null).andExpect(status().isConflict());
		assertUnchanged(id, AppointmentStatus.BOOKED, 0);

		setStatus(id, AppointmentStatus.CHECKED_IN);
		transition(adminBearer, id, "IN_PROGRESS", null).andExpect(status().isConflict());
		assertUnchanged(id, AppointmentStatus.CHECKED_IN, 0);
	}

	@Test
	void returns403ForAnotherVetOnEveryTransitionAndLeavesStatusAndAuditUntouched() throws Exception {
		String adminBearer = testUsers.adminBearer();
		Employee assigned = testUsers.createVet();
		String otherVetBearer = testUsers.vetBearer();
		long id = createAppointment(adminBearer, createPet("Rex"), assigned);
		setStatus(id, AppointmentStatus.CHECKED_IN);

		transition(otherVetBearer, id, "IN_PROGRESS", null).andExpect(status().isForbidden());
		transition(otherVetBearer, id, "CANCELLED", "Not mine").andExpect(status().isForbidden());

		assertUnchanged(id, AppointmentStatus.CHECKED_IN, 0);
	}

	@Test
	void returns409ForTheAssignedVetOnAnAdminOnlyEdge() throws Exception {
		String adminBearer = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		long id = createAppointment(adminBearer, createPet("Rex"), vet);
		setStatus(id, AppointmentStatus.READY);

		transition(testUsers.bearer(vet), id, "PAID", null).andExpect(status().isConflict());

		assertUnchanged(id, AppointmentStatus.READY, 0);
	}

	@Test
	void returns409WhenMovingToReadyWithAnEmptyOrBlankDiagnosis() throws Exception {
		String adminBearer = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		String vetBearer = testUsers.bearer(vet);
		long id = createAppointment(adminBearer, createPet("Rex"), vet);
		setStatus(id, AppointmentStatus.IN_PROGRESS);

		transition(vetBearer, id, "READY", null).andExpect(status().isConflict());
		patchDiagnosis(vetBearer, id, "   ").andExpect(status().isOk());
		transition(vetBearer, id, "READY", null).andExpect(status().isConflict());

		assertUnchanged(id, AppointmentStatus.IN_PROGRESS, 0);
	}

	@Test
	void returns409WhenPuttingOnHoldWithoutAReason() throws Exception {
		String adminBearer = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		long id = createAppointment(adminBearer, createPet("Rex"), vet);
		setStatus(id, AppointmentStatus.IN_PROGRESS);

		transition(testUsers.bearer(vet), id, "ON_HOLD", null).andExpect(status().isConflict());

		assertUnchanged(id, AppointmentStatus.IN_PROGRESS, 0);
	}

	@Test
	void returns409WhenCheckingInASoftDeletedPet() throws Exception {
		String adminBearer = testUsers.adminBearer();
		Pet pet = createPet("Gone");
		long id = createAppointment(adminBearer, pet, testUsers.createVet());
		pet.markDeleted(clock.instant());
		petRepository.save(pet);

		transition(adminBearer, id, "CHECKED_IN", null).andExpect(status().isConflict());

		assertUnchanged(id, AppointmentStatus.BOOKED, 0);
	}

	@Test
	void returns409WhenCheckingInAPetOfASoftDeletedOwner() throws Exception {
		String adminBearer = testUsers.adminBearer();
		Pet pet = createPet("Orphan");
		long id = createAppointment(adminBearer, pet, testUsers.createVet());
		Owner owner = ownerRepository.findById(pet.getOwner().getId()).orElseThrow();
		owner.markDeleted(clock.instant());
		ownerRepository.save(owner);

		transition(adminBearer, id, "CHECKED_IN", null).andExpect(status().isConflict());

		assertUnchanged(id, AppointmentStatus.BOOKED, 0);
	}

	@Test
	void adminRollbackFromReadyToInProgressWithAReasonWritesOneRollbackAuditRow() throws Exception {
		Employee admin = testUsers.createAdmin();
		String adminBearer = testUsers.bearer(admin);
		long id = createAppointment(adminBearer, createPet("Rex"), testUsers.createVet());
		setStatus(id, AppointmentStatus.READY);

		transition(adminBearer, id, "IN_PROGRESS", "Diagnosis was wrong").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"));

		List<AuditLog> rows = auditRows(id);
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0).getAction()).isEqualTo(AuditAction.STATUS_ROLLBACK);
		assertThat(rows.get(0).getEmployeeId()).isEqualTo(admin.getId());
		assertThat(rows.get(0).getOldValue()).isEqualTo("status=READY");
		assertThat(rows.get(0).getNewValue()).isEqualTo("status=IN_PROGRESS; reason=Diagnosis was wrong");
	}

	@Test
	void returns409WhenAnAdminRollsBackWithoutAReason() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(adminBearer, createPet("Rex"), testUsers.createVet());
		setStatus(id, AppointmentStatus.READY);

		transition(adminBearer, id, "IN_PROGRESS", null).andExpect(status().isConflict());
		transition(adminBearer, id, "IN_PROGRESS", " ").andExpect(status().isConflict());

		assertUnchanged(id, AppointmentStatus.READY, 0);
	}

	@Test
	void returns409WhenTheAssignedVetAttemptsARollback() throws Exception {
		String adminBearer = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		long id = createAppointment(adminBearer, createPet("Rex"), vet);
		setStatus(id, AppointmentStatus.READY);

		transition(testUsers.bearer(vet), id, "IN_PROGRESS", "Need to fix").andExpect(status().isConflict());

		assertUnchanged(id, AppointmentStatus.READY, 0);
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "CLOSED", "CANCELLED" })
	void returns409WhenRollingBackOrMovingOutOfATerminalStatus(AppointmentStatus terminal) throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(adminBearer, createPet("Rex"), testUsers.createVet());
		setStatus(id, terminal);

		for (AppointmentStatus target : AppointmentStatus.values()) {
			transition(adminBearer, id, target.name(), "Because").andExpect(status().isConflict());
		}

		assertUnchanged(id, terminal, 0);
	}

	@Test
	void returns409ForASelfTransition() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(adminBearer, createPet("Rex"), testUsers.createVet());

		transition(adminBearer, id, "BOOKED", "Same").andExpect(status().isConflict());

		assertUnchanged(id, AppointmentStatus.BOOKED, 0);
	}

	@Test
	void returns401WithoutTokenAnd400ForMissingOrUnknownTargetAnd404ForUnknownAppointment() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(adminBearer, createPet("Rex"), testUsers.createVet());

		mockMvc.perform(post("/api/appointments/" + id + "/transitions").contentType(MediaType.APPLICATION_JSON)
				.content("{\"targetStatus\":\"CHECKED_IN\"}")).andExpect(status().isUnauthorized());
		postTransition(adminBearer, id, "{}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].field").value("targetStatus"));
		postTransition(adminBearer, id, "{\"targetStatus\":\"NOPE\"}").andExpect(status().isBadRequest());
		transition(adminBearer, 999_999L, "CHECKED_IN", null).andExpect(status().isNotFound());

		assertUnchanged(id, AppointmentStatus.BOOKED, 0);
	}

	@Test
	void twoConcurrentIdenticalTransitionsAcceptExactlyOneAndWriteOneAuditRow() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createAppointment(adminBearer, createPet("Rex"), testUsers.createVet());
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			List<Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				Callable<Integer> call = () -> {
					start.await();
					return transition(adminBearer, id, "CHECKED_IN", null).andReturn().getResponse().getStatus();
				};
				results.add(executor.submit(call));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> result : results) {
				statuses.add(result.get());
			}
			assertThat(statuses).containsExactlyInAnyOrder(200, 409);
		}
		finally {
			executor.shutdownNow();
		}

		assertUnchanged(id, AppointmentStatus.CHECKED_IN, 1);
	}

	private void assertUnchanged(long id, AppointmentStatus expectedStatus, int expectedAuditRows) {
		assertThat(statusOf(id)).isEqualTo(expectedStatus);
		assertThat(auditRows(id)).hasSize(expectedAuditRows);
	}

	private AppointmentStatus statusOf(long id) {
		String value = jdbcTemplate.queryForObject("select status from appointments where id = ?", String.class, id);
		return AppointmentStatus.valueOf(value);
	}

	/** The audit rows of the appointment, oldest first. */
	private List<AuditLog> auditRows(long id) {
		List<AuditLog> rows = new ArrayList<>(auditLogRepository
				.search("APPOINTMENT", id, null, null, (Instant) null, (Instant) null, PageRequest.of(0, 100))
				.getContent());
		Collections.reverse(rows);
		return rows;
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

	private long createAppointment(String bearer, Pet pet, Employee vet) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("petId", pet.getId());
		body.put("vetId", vet.getId());
		body.put("dateTime", BASE.toString());
		body.put("complaint", "Check-up");
		String response = mockMvc.perform(post("/api/appointments").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(response).get("id").asLong();
	}

	private ResultActions transition(String bearer, long id, String target, String reason) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("targetStatus", target);
		body.put("reason", reason);
		return postTransition(bearer, id, objectMapper.writeValueAsString(body));
	}

	private ResultActions postTransition(String bearer, long id, String json) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions patchDiagnosis(String bearer, long id, String diagnosis) throws Exception {
		return mockMvc.perform(patch("/api/appointments/" + id + "/clinical-notes")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("diagnosis", diagnosis))));
	}
}
