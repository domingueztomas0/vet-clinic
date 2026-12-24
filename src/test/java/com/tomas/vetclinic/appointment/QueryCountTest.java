package com.tomas.vetclinic.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;

import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.MedicationRepository;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.catalog.ServiceItemRepository;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.security.TestUsers;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * N+1 guard: the number of prepared statements behind the appointment list and the pet history does not grow with
 * the number of rows. Both pages stay below {@code default_batch_fetch_size=50}, so the line items, prescriptions,
 * payments and the proxies they point to (services, medications, performers) load in batches. Every appointment has
 * its own service, medication and performer, so a per-row query would show up as a larger count.
 *
 * <p>
 * Hibernate statistics are switched on through the test properties, which gives this class its own Spring context.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
class QueryCountTest {

	private static final LocalDateTime WHEN = LocalDateTime.of(2033, 2, 1, 9, 0);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private AppointmentSeeder seeder;

	@Autowired
	private AppointmentRepository appointmentRepository;

	@Autowired
	private ServiceItemRepository serviceItemRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void theStatementCountOfTheListAndTheHistoryDoesNotGrowWithTheNumberOfRows() throws Exception {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		assertThat(statistics.isStatisticsEnabled()).as("hibernate statistics are on").isTrue();
		String admin = testUsers.adminBearer();
		Pet few = petWithAppointments(3);
		Pet many = petWithAppointments(12);
		String listOfFew = "/api/appointments?petId=" + few.getId();
		String listOfMany = "/api/appointments?petId=" + many.getId();
		String historyOfFew = "/api/pets/" + few.getId() + "/history";
		String historyOfMany = "/api/pets/" + many.getId() + "/history";

		// A first call of each kind warms everything up, so that only the steady-state statements are counted.
		statementsOf(listOfFew, admin, 3);
		statementsOf(historyOfFew, admin, 3);

		long listFew = statementsOf(listOfFew, admin, 3);
		long listFewAgain = statementsOf(listOfFew, admin, 3);
		long listMany = statementsOf(listOfMany, admin, 12);
		long historyFew = statementsOf(historyOfFew, admin, 3);
		long historyFewAgain = statementsOf(historyOfFew, admin, 3);
		long historyMany = statementsOf(historyOfMany, admin, 12);

		assertThat(listFewAgain).as("the count for 3 rows is stable").isEqualTo(listFew);
		assertThat(historyFewAgain).as("the count for 3 rows is stable").isEqualTo(historyFew);
		assertThat(listMany).as("statements for the list of 12 appointments").isEqualTo(listFew);
		assertThat(historyMany).as("statements for the history of 12 appointments").isEqualTo(historyFew);
		assertThat(listFew).as("a handful of batched statements, not one per row").isLessThan(15);
		assertThat(historyFew).isLessThan(15);
	}

	/** Calls the endpoint as the given user, checks that it returned {@code rows} complete rows, and counts statements. */
	private long statementsOf(String url, String bearer, int rows) throws Exception {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.clear();
		mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(rows))
				.andExpect(jsonPath("$.content[0].lineItems.length()").value(1))
				.andExpect(jsonPath("$.content[0].prescriptions.length()").value(1))
				.andExpect(jsonPath("$.content[0].payments.length()").value(1))
				.andExpect(jsonPath("$.content[" + (rows - 1) + "].payments.length()").value(1));
		return statistics.getPrepareStatementCount();
	}

	/** A pet with {@code count} appointments, each with a line item, a prescription and a payment of its own. */
	private Pet petWithAppointments(int count) {
		Pet pet = seeder.pet(seeder.owner());
		Employee vet = testUsers.createVet();
		for (int i = 0; i < count; i++) {
			Appointment appointment = seeder.appointment(pet, vet, AppointmentStatus.READY, WHEN.plusDays(i));
			Long id = appointment.getId();
			ServiceItem service = serviceItemRepository.save(
					new ServiceItem("QC-" + UUID.randomUUID(), "Query count service", 10, new BigDecimal("10.00")));
			Medication medication = medicationRepository.save(new Medication("QC-" + UUID.randomUUID(),
					"Query count medication", "tablet", new BigDecimal("1.00"), new BigDecimal("2.00")));
			Employee performer = testUsers.createVet();
			new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
				Appointment loaded = appointmentRepository.findById(id).orElseThrow();
				loaded.addServiceLineItem(service, 1, performer);
				loaded.addPrescription(medication, "1 tablet", "daily", 5);
				loaded.addPayment(new BigDecimal("1.00"), LocalDate.now());
			});
		}
		return pet;
	}
}
