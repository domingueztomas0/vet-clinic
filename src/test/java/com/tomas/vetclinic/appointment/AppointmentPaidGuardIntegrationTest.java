package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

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
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.ObjectMapper;

/**
 * Covers the READY to PAID balance guard over HTTP. Line items and payments do not exist yet (INC-12 and INC-13),
 * so the non-zero balance is simulated by letting the repository return an appointment whose balance is stubbed.
 */
@IntegrationTest
class AppointmentPaidGuardIntegrationTest {

	private static final AtomicLong PHONE_SEQUENCE = new AtomicLong(920_000_000L);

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
	private ObjectMapper objectMapper;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@MockitoSpyBean
	private AppointmentRepository appointmentRepository;

	@Test
	void returns409WhenMovingToPaidWithANonZeroBalanceAndKeepsStatusReady() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointment(adminBearer);
		stubBalance(id, new BigDecimal("30.00"));

		transition(adminBearer, id, "PAID").andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Cannot move from READY to PAID: The balance must be exactly zero"));

		assertThat(statusOf(id)).isEqualTo("READY");
		assertThat(auditRowCount(id)).isZero();
	}

	@Test
	void returns409ForAPennyOfBalanceInEitherDirection() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointment(adminBearer);

		for (String balance : new String[] { "0.01", "-0.01" }) {
			stubBalance(id, new BigDecimal(balance));
			transition(adminBearer, id, "PAID").andExpect(status().isConflict());
		}

		assertThat(statusOf(id)).isEqualTo("READY");
		assertThat(auditRowCount(id)).isZero();
	}

	@Test
	void movesToPaidWhenTheBalanceIsZero() throws Exception {
		String adminBearer = testUsers.adminBearer();
		long id = createReadyAppointment(adminBearer);
		Mockito.reset(appointmentRepository);

		transition(adminBearer, id, "PAID").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID"));

		assertThat(statusOf(id)).isEqualTo("PAID");
		assertThat(auditRowCount(id)).isEqualTo(1);
	}

	private void stubBalance(long id, BigDecimal balance) {
		Mockito.reset(appointmentRepository);
		Appointment real = transactionTemplate.execute(status -> {
			Appointment loaded = appointmentRepository.findDetailedById(id).orElseThrow();
			loaded.getPet().getOwner().isDeleted();
			return loaded;
		});
		Appointment spy = Mockito.spy(real);
		doReturn(balance).when(spy).getBalance();
		doReturn(Optional.of(spy)).when(appointmentRepository).findDetailedById(id);
	}

	private long createReadyAppointment(String adminBearer) throws Exception {
		Employee vet = testUsers.createVet();
		Owner owner = ownerRepository.save(new Owner("Owner", "+" + PHONE_SEQUENCE.incrementAndGet(), null));
		Pet pet = new Pet(owner);
		pet.update("Rex", Species.DOG, null, Sex.UNKNOWN, null, null, null, null);
		petRepository.save(pet);
		Map<String, Object> body = Map.of("petId", pet.getId(), "vetId", vet.getId(),
				"dateTime", LocalDateTime.of(2033, 1, 3, 9, 0).toString(), "complaint", "Check-up");
		String response = mockMvc.perform(post("/api/appointments").header(HttpHeaders.AUTHORIZATION, adminBearer)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		long id = objectMapper.readTree(response).get("id").asLong();
		jdbcTemplate.update("update appointments set status = 'READY' where id = ?", id);
		return id;
	}

	private ResultActions transition(String bearer, long id, String target) throws Exception {
		return mockMvc.perform(post("/api/appointments/" + id + "/transitions")
				.header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("targetStatus", target))));
	}

	private String statusOf(long id) {
		return jdbcTemplate.queryForObject("select status from appointments where id = ?", String.class, id);
	}

	private long auditRowCount(long id) {
		return auditLogRepository.search("APPOINTMENT", id, null, null, null, null, PageRequest.of(0, 10))
				.getTotalElements();
	}
}
