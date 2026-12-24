package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.catalog.ServiceItemRepository;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * VET isolation sweep (acceptance 10): one real appointment is assigned to vet A, and vet B calls every endpoint that
 * reads or changes it. Each call is answered with 403 and changes nothing (status, version, audit rows, line items,
 * prescriptions, payments and clinical notes are the same afterwards). The list and the history show vet B only vet
 * B's own rows. Lives in the {@code appointment} package to reuse the package-private {@link AppointmentSeeder}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class VetIsolationSweepTest {

	private static final LocalDateTime WHEN = LocalDateTime.of(2032, 7, 14, 9, 0);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private AppointmentSeeder seeder;

	@Autowired
	private ServiceItemRepository serviceItemRepository;

	@Autowired
	private AppointmentRepository appointmentRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	/** A request that can be made with any bearer token. */
	private interface Call {

		ResultActions with(String bearer) throws Exception;
	}

	private record Attempt(String name, Call call) {
	}

	/** Everything a rejected request must leave untouched. */
	private record Snapshot(String status, long version, long auditRows, long lineItems, long prescriptions,
			long payments, String anamnesis, String diagnosis) {
	}

	private final class Fixture {

		final Employee vetA = testUsers.createVet();

		final Employee vetB = testUsers.createVet();

		final Pet pet = seeder.pet(seeder.owner());

		final Long appointmentId;

		final Long lineItemId;

		final Long prescriptionId;

		final Medication medication;

		final ServiceItem service;

		Fixture() {
			Appointment appointment = seeder.appointment(pet, vetA, AppointmentStatus.IN_PROGRESS, WHEN);
			appointmentId = appointment.getId();
			medication = seeder.withNotesAndPrescription(appointmentId, "Itchy skin", "Allergic dermatitis");
			service = serviceItemRepository.save(new ServiceItem("ISO-" + UUID.randomUUID(), "Isolation service", 15,
					new BigDecimal("40.00")));
			new TransactionTemplate(transactionManager).executeWithoutResult(
					tx -> appointmentRepository.findById(appointmentId).orElseThrow().addServiceLineItem(service, 1,
							vetA));
			lineItemId = jdbcTemplate.queryForObject("select id from line_items where appointment_id = ?", Long.class,
					appointmentId);
			prescriptionId = jdbcTemplate.queryForObject("select id from prescriptions where appointment_id = ?",
					Long.class, appointmentId);
		}

		Snapshot snapshot() {
			return new Snapshot(
					jdbcTemplate.queryForObject("select status from appointments where id = ?", String.class,
							appointmentId),
					jdbcTemplate.queryForObject("select version from appointments where id = ?", Long.class,
							appointmentId),
					count("audit_logs where entity_type = 'APPOINTMENT' and entity_id"), count("line_items where appointment_id"),
					count("prescriptions where appointment_id"), count("payments where appointment_id"),
					jdbcTemplate.queryForObject("select anamnesis from appointments where id = ?", String.class,
							appointmentId),
					jdbcTemplate.queryForObject("select diagnosis from appointments where id = ?", String.class,
							appointmentId));
		}

		private long count(String tableAndFilter) {
			return jdbcTemplate.queryForObject("select count(*) from " + tableAndFilter + " = ?", Long.class,
					appointmentId);
		}

		String base() {
			return "/api/appointments/" + appointmentId;
		}

		List<Attempt> attempts() {
			List<Attempt> attempts = new ArrayList<>();
			attempts.add(new Attempt("GET appointment", bearer -> send(HttpMethod.GET, base(), bearer, null)));
			attempts.add(new Attempt("GET payments", bearer -> send(HttpMethod.GET, base() + "/payments", bearer, null)));
			attempts.add(new Attempt("PATCH clinical notes", bearer -> send(HttpMethod.PATCH, base() + "/clinical-notes",
					bearer, "{\"diagnosis\":\"Overwritten by the wrong vet\"}")));
			attempts.add(new Attempt("POST transition to ON_HOLD", bearer -> send(HttpMethod.POST, base() + "/transitions",
					bearer, "{\"targetStatus\":\"ON_HOLD\",\"reason\":\"Not my patient\"}")));
			attempts.add(new Attempt("POST transition to READY", bearer -> send(HttpMethod.POST, base() + "/transitions",
					bearer, "{\"targetStatus\":\"READY\"}")));
			attempts.add(new Attempt("POST line item", bearer -> send(HttpMethod.POST, base() + "/line-items", bearer,
					"{\"serviceId\":" + service.getId() + ",\"quantity\":1}")));
			attempts.add(new Attempt("DELETE line item", bearer -> send(HttpMethod.DELETE,
					base() + "/line-items/" + lineItemId, bearer, null)));
			attempts.add(new Attempt("POST prescription", bearer -> send(HttpMethod.POST, base() + "/prescriptions",
					bearer, "{\"medicationId\":" + medication.getId()
							+ ",\"dosage\":\"2 tablets\",\"frequency\":\"daily\",\"courseDays\":3}")));
			attempts.add(new Attempt("DELETE prescription", bearer -> send(HttpMethod.DELETE,
					base() + "/prescriptions/" + prescriptionId, bearer, null)));
			attempts.add(new Attempt("POST payment", bearer -> send(HttpMethod.POST, base() + "/payments", bearer,
					"{\"amount\":1.00}")));
			return attempts;
		}
	}

	private ResultActions send(HttpMethod method, String url, String bearer, String body) throws Exception {
		var request = MockMvcRequestBuilders.request(method, url).header(HttpHeaders.AUTHORIZATION, bearer);
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(request);
	}

	@Test
	void anotherVetGets403OnEveryEndpointOfTheAppointmentAndNothingChanges() throws Exception {
		Fixture fixture = new Fixture();
		String vetB = testUsers.bearer(fixture.vetB);
		Snapshot before = fixture.snapshot();
		assertThat(before.lineItems()).isEqualTo(1);
		assertThat(before.prescriptions()).isEqualTo(1);

		for (Attempt attempt : fixture.attempts()) {
			attempt.call().with(vetB).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.status").value(403))
					.andExpect(jsonPath("$.error").value("Forbidden"));
			assertThat(fixture.snapshot()).as("state after the rejected request: " + attempt.name()).isEqualTo(before);
		}
	}

	@Test
	void anotherVetSeesNoneOfTheRowsInTheListAndTheHistory() throws Exception {
		Fixture fixture = new Fixture();
		String vetB = testUsers.bearer(fixture.vetB);

		send(HttpMethod.GET, "/api/appointments", vetB, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0))
				.andExpect(jsonPath("$.page.totalElements").value(0));
		send(HttpMethod.GET, "/api/appointments?petId=" + fixture.pet.getId() + "&vetId=" + fixture.vetA.getId(), vetB,
				null).andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(0));
		send(HttpMethod.GET, "/api/pets/" + fixture.pet.getId() + "/history", vetB, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0))
				.andExpect(jsonPath("$.page.totalElements").value(0));
	}

	@Test
	void theAssignedVetStillSucceedsOnItsOwnAppointment() throws Exception {
		Fixture fixture = new Fixture();
		String vetA = testUsers.bearer(fixture.vetA);

		send(HttpMethod.GET, fixture.base(), vetA, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(fixture.appointmentId));
		send(HttpMethod.GET, fixture.base() + "/payments", vetA, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));
		send(HttpMethod.GET, "/api/appointments?petId=" + fixture.pet.getId(), vetA, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(fixture.appointmentId));
		send(HttpMethod.GET, "/api/pets/" + fixture.pet.getId() + "/history", vetA, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(fixture.appointmentId));

		send(HttpMethod.PATCH, fixture.base() + "/clinical-notes", vetA, "{\"examinationNotes\":\"Red patches\"}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.examinationNotes").value("Red patches"));
		send(HttpMethod.POST, fixture.base() + "/line-items", vetA,
				"{\"serviceId\":" + fixture.service.getId() + ",\"quantity\":2}").andExpect(status().isCreated())
				.andExpect(jsonPath("$.lineItems.length()").value(2));
		send(HttpMethod.DELETE, fixture.base() + "/line-items/" + fixture.lineItemId, vetA, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.lineItems.length()").value(1));
		send(HttpMethod.POST, fixture.base() + "/prescriptions", vetA, "{\"medicationId\":" + fixture.medication.getId()
				+ ",\"dosage\":\"2 tablets\",\"frequency\":\"daily\",\"courseDays\":3}").andExpect(status().isCreated())
				.andExpect(jsonPath("$.prescriptions.length()").value(2));
		send(HttpMethod.DELETE, fixture.base() + "/prescriptions/" + fixture.prescriptionId, vetA, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.prescriptions.length()").value(1));
		send(HttpMethod.POST, fixture.base() + "/transitions", vetA,
				"{\"targetStatus\":\"ON_HOLD\",\"reason\":\"Waiting for the allergy panel\"}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ON_HOLD"));
	}
}
