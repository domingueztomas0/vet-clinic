package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.appointment.statemachine.TransitionContext;
import com.tomas.vetclinic.audit.AuditService;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.catalog.ServiceItemRepository;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.Role;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.pet.Species;
import com.tomas.vetclinic.security.CurrentUser;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Transition scenarios that need a hook into the running service: a concurrent modification between the service's load
 * and its flush, a non-zero balance (line items and payments exist only from INC-12 and INC-13), a failing audit write,
 * and the context handed to the state machine. The hooks are Mockito spies that call the real code unless stated. The
 * concurrent change is committed in its own {@code REQUIRES_NEW} transaction (a plain {@code JdbcTemplate} call would
 * join the request's transaction and be rolled back with it).
 */
@SpringBootTest
@AutoConfigureMockMvc
class AppointmentTransitionHooksTest {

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
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoSpyBean
	private CurrentUser currentUser;

	@MockitoSpyBean
	private AppointmentStateMachine stateMachine;

	@MockitoSpyBean
	private AuditService auditService;

	private Employee admin;

	private Employee vet;

	private Appointment seed(AppointmentStatus status) {
		admin = testUsers.createAdmin();
		vet = testUsers.createVet();
		Owner owner = ownerRepository.save(new Owner("Hook Owner",
				"+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L), null));
		Pet pet = petRepository.save(new Pet(owner, "Hook Pet", Species.DOG));
		Appointment appointment = new Appointment(LocalDateTime.of(2030, 4, 1, 9, 0), pet, vet, admin, "Checkup");
		appointment.setStatus(status);
		return appointmentRepository.save(appointment);
	}

	private ResultActions transition(Employee actor, Long id, AppointmentStatus target, String reason)
			throws Exception {
		String body = reason == null ? "{\"targetStatus\":\"" + target + "\"}"
				: "{\"targetStatus\":\"" + target + "\",\"reason\":\"" + reason + "\"}";
		return mockMvc.perform(post("/api/appointments/" + id + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, testUsers.bearer(actor)).contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private String statusOf(Long id) {
		return jdbcTemplate.queryForObject("select status from appointments where id = ?", String.class, id);
	}

	private long versionOf(Long id) {
		return jdbcTemplate.queryForObject("select version from appointments where id = ?", Long.class, id);
	}

	private List<Map<String, Object>> auditRows(Long id) {
		return jdbcTemplate.queryForList(
				"select action from audit_logs where entity_type = 'APPOINTMENT' and entity_id = ?", id);
	}

	@Test
	void staleWriteOfTheSameAppointmentFailsBecauseOfTheVersionField() {
		Long id = seed(AppointmentStatus.BOOKED).getId();
		TransactionTemplate transactions = new TransactionTemplate(transactionManager);

		Appointment staleCopy = transactions.execute(tx -> appointmentRepository.findById(id).orElseThrow());
		transactions.executeWithoutResult(tx -> {
			Appointment fresh = appointmentRepository.findById(id).orElseThrow();
			fresh.setStatus(AppointmentStatus.CHECKED_IN);
			appointmentRepository.saveAndFlush(fresh);
		});
		assertThat(versionOf(id)).isEqualTo(1L);

		assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
			staleCopy.setStatus(AppointmentStatus.CANCELLED);
			appointmentRepository.saveAndFlush(staleCopy);
		})).isInstanceOf(ObjectOptimisticLockingFailureException.class);

		assertThat(statusOf(id)).isEqualTo("CHECKED_IN");
		assertThat(versionOf(id)).isEqualTo(1L);
	}

	@Test
	void returns409AndKeepsTheStatusWhenAnotherChangeCommitsBetweenTheLoadAndTheFlush() throws Exception {
		Long id = seed(AppointmentStatus.BOOKED).getId();
		AtomicBoolean bumped = new AtomicBoolean();
		TransactionTemplate otherTransaction = new TransactionTemplate(transactionManager);
		otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		doAnswer(invocation -> {
			if (bumped.compareAndSet(false, true)) {
				otherTransaction.executeWithoutResult(tx -> jdbcTemplate
						.update("update appointments set version = version + 1 where id = ?", id));
			}
			return invocation.callRealMethod();
		}).when(currentUser).role();

		transition(admin, id, AppointmentStatus.CHECKED_IN, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.error").value("Conflict"))
				.andExpect(jsonPath("$.message").value("The appointment was modified concurrently, reload and retry"))
				.andExpect(jsonPath("$.path").value("/api/appointments/" + id + "/transitions"));

		assertThat(bumped).isTrue();
		assertThat(statusOf(id)).isEqualTo("BOOKED");
		assertThat(versionOf(id)).isEqualTo(1L);
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void succeedsWhenAnotherChangeCommittedBeforeTheRequestBecauseTheServiceLoadsTheCurrentVersion() throws Exception {
		Long id = seed(AppointmentStatus.BOOKED).getId();
		jdbcTemplate.update("update appointments set version = version + 1 where id = ?", id);

		transition(admin, id, AppointmentStatus.CHECKED_IN, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CHECKED_IN"))
				.andExpect(jsonPath("$.version").value(2));

		assertThat(auditRows(id)).hasSize(1);
	}

	@Test
	void returns409WhenPayingWithANonZeroBalance() throws Exception {
		Long id = seed(AppointmentStatus.READY).getId();
		AppointmentStateMachine real = new AppointmentStateMachine();
		doAnswer(invocation -> {
			TransitionContext ctx = invocation.getArgument(2);
			TransitionContext owing = new TransitionContext(ctx.actorRole(), ctx.actorEmployeeId(),
					ctx.assignedVetId(), ctx.reason(), ctx.diagnosis(), new BigDecimal("25.50"), ctx.petActive(),
					ctx.ownerActive());
			return real.decide(invocation.getArgument(0), invocation.getArgument(1), owing);
		}).when(stateMachine).decide(any(), any(), any());

		transition(admin, id, AppointmentStatus.PAID, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Cannot move appointment from READY to PAID: "
						+ "the balance must be exactly zero"));

		assertThat(statusOf(id)).isEqualTo("READY");
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void anAuditFailureRollsTheStatusChangeBack() throws Exception {
		Long id = seed(AppointmentStatus.BOOKED).getId();
		new TransactionTemplate(transactionManager).executeWithoutResult(tx -> doThrow(
				new IllegalStateException("audit store down")).when(auditService).record(any(), any(), any(), any(),
						any()));

		transition(admin, id, AppointmentStatus.CHECKED_IN, null).andExpect(status().isInternalServerError());

		assertThat(statusOf(id)).isEqualTo("BOOKED");
		assertThat(versionOf(id)).isZero();
		assertThat(auditRows(id)).isEmpty();
	}

	private ServiceItem saveService() {
		return serviceItemRepository
				.save(new ServiceItem("HOOK-" + UUID.randomUUID(), "Hook service", 15, new BigDecimal("25.00")));
	}

	private ResultActions addLineItem(Employee actor, Long id, ServiceItem service) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/line-items")
				.header(HttpHeaders.AUTHORIZATION, testUsers.bearer(actor)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"serviceId\":" + service.getId() + ",\"quantity\":2}"));
	}

	private long lineItemCount(Long id) {
		return jdbcTemplate.queryForObject("select count(*) from line_items where appointment_id = ?", Long.class,
				id);
	}

	private void failAuditWrites() {
		new TransactionTemplate(transactionManager).executeWithoutResult(tx -> doThrow(
				new IllegalStateException("audit store down")).when(auditService).record(any(), any(), any(), any(),
						any()));
	}

	@Test
	void anAuditFailureRollsTheLineItemAddBack() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = saveService();
		failAuditWrites();

		addLineItem(vet, id, service).andExpect(status().isInternalServerError());

		assertThat(lineItemCount(id)).isZero();
		assertThat(versionOf(id)).isZero();
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void anAuditFailureRollsTheLineItemRemovalBack() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		addLineItem(vet, id, saveService()).andExpect(status().isCreated());
		Long itemId = jdbcTemplate.queryForObject("select id from line_items where appointment_id = ?", Long.class,
				id);
		failAuditWrites();

		mockMvc.perform(delete("/api/appointments/" + id + "/line-items/" + itemId).header(HttpHeaders.AUTHORIZATION,
				testUsers.bearer(vet))).andExpect(status().isInternalServerError());

		assertThat(lineItemCount(id)).isEqualTo(1L);
		assertThat(versionOf(id)).isEqualTo(1L);
		assertThat(auditRows(id)).hasSize(1);
	}

	@Test
	void returns409WhenAnotherChangeCommitsWhileALineItemIsBeingAdded() throws Exception {
		Long id = seed(AppointmentStatus.IN_PROGRESS).getId();
		ServiceItem service = saveService();
		AtomicBoolean bumped = new AtomicBoolean();
		TransactionTemplate otherTransaction = new TransactionTemplate(transactionManager);
		otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		doAnswer(invocation -> {
			if (bumped.compareAndSet(false, true)) {
				otherTransaction.executeWithoutResult(tx -> jdbcTemplate
						.update("update appointments set status = 'READY', version = version + 1 where id = ?", id));
			}
			return invocation.callRealMethod();
		}).when(currentUser).role();

		addLineItem(vet, id, service).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("The appointment was modified concurrently, reload and retry"));

		assertThat(bumped).isTrue();
		assertThat(statusOf(id)).isEqualTo("READY");
		assertThat(versionOf(id)).isEqualTo(1L);
		assertThat(lineItemCount(id)).isZero();
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void aVersionIncrementOfALineItemChangeBetweenTheLoadAndTheFlushOfATransitionMakesItFailWith409()
			throws Exception {
		Long id = seed(AppointmentStatus.BOOKED).getId();
		AtomicBoolean added = new AtomicBoolean();
		TransactionTemplate otherTransaction = new TransactionTemplate(transactionManager);
		otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		doAnswer(invocation -> {
			if (added.compareAndSet(false, true)) {
				otherTransaction.executeWithoutResult(tx -> appointmentRepository.findByIdForVersionIncrement(id)
						.orElseThrow());
			}
			return invocation.callRealMethod();
		}).when(currentUser).role();

		transition(admin, id, AppointmentStatus.CHECKED_IN, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("The appointment was modified concurrently, reload and retry"));

		assertThat(added).isTrue();
		assertThat(statusOf(id)).isEqualTo("BOOKED");
		assertThat(versionOf(id)).isEqualTo(1L);
		assertThat(auditRows(id)).isEmpty();
	}

	@Test
	void theServiceHandsTheCurrentSituationToTheStateMachine() throws Exception {
		Appointment appointment = seed(AppointmentStatus.IN_PROGRESS);
		appointment.setDiagnosis("Ear infection");
		appointmentRepository.save(appointment);
		Long id = appointment.getId();

		transition(vet, id, AppointmentStatus.ON_HOLD, "Waiting").andExpect(status().isOk());

		ArgumentCaptor<TransitionContext> captor = ArgumentCaptor.forClass(TransitionContext.class);
		verify(stateMachine).decide(any(), any(), captor.capture());
		TransitionContext ctx = captor.getValue();
		assertThat(ctx.actorRole()).isEqualTo(Role.VET);
		assertThat(ctx.actorEmployeeId()).isEqualTo(vet.getId());
		assertThat(ctx.assignedVetId()).isEqualTo(vet.getId());
		assertThat(ctx.reason()).isEqualTo("Waiting");
		assertThat(ctx.diagnosis()).isEqualTo("Ear infection");
		assertThat(ctx.balance()).isEqualByComparingTo(BigDecimal.ZERO);
		assertThat(ctx.petActive()).isTrue();
		assertThat(ctx.ownerActive()).isTrue();
	}
}
