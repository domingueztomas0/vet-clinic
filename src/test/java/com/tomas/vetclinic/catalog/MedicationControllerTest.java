package com.tomas.vetclinic.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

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

@SpringBootTest
@AutoConfigureMockMvc
class MedicationControllerTest {

	private static final String BASE = "/api/medications";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private static String uniqueSku() {
		return "MED-" + UUID.randomUUID().toString().substring(0, 8);
	}

	private static String json(String sku, String name, String dosageForm, Object purchase, Object sale) {
		return "{\"sku\":" + quote(sku) + ",\"name\":" + quote(name) + ",\"dosageForm\":" + quote(dosageForm)
				+ ",\"purchasePrice\":" + purchase + ",\"salePrice\":" + sale + "}";
	}

	private static String quote(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private ResultActions create(String bearer, String body) throws Exception {
		return mockMvc.perform(post(BASE).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions update(String bearer, Long id, String body) throws Exception {
		return mockMvc.perform(put(BASE + "/" + id).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private Medication saveMedication(String name) {
		return medicationRepository.save(
				new Medication(uniqueSku(), name, "TABLET", new BigDecimal("2.00"), new BigDecimal("4.50")));
	}

	@Test
	void adminCreatesMedicationAndReadsItBack() throws Exception {
		String admin = testUsers.adminBearer();
		String sku = uniqueSku();

		create(admin, json(sku, "Amoxicillin", "TABLET", "1.20", "3.75"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.sku").value(sku))
				.andExpect(jsonPath("$.name").value("Amoxicillin"))
				.andExpect(jsonPath("$.dosageForm").value("TABLET"))
				.andExpect(jsonPath("$.purchasePrice").value(1.2))
				.andExpect(jsonPath("$.salePrice").value(3.75))
				.andExpect(jsonPath("$.createdAt").isString());

		Medication saved = medicationRepository.findAll().stream().filter(m -> m.getSku().equals(sku)).findFirst()
				.orElseThrow();
		assertThat(saved.getSalePrice()).isEqualByComparingTo("3.75");
		mockMvc.perform(get(BASE + "/" + saved.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sku").value(sku));
	}

	@Test
	void returns400WhenNameBlankOrPriceNegativeOrFieldsMissing() throws Exception {
		String admin = testUsers.adminBearer();

		create(admin, json(uniqueSku(), " ", "TABLET", "1.00", "2.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("name")));
		create(admin, json(uniqueSku(), "Neg purchase", "TABLET", "-1.00", "2.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("purchasePrice")));
		create(admin, json(uniqueSku(), "Neg sale", "TABLET", "1.00", "-2.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("salePrice")));
		create(admin, json(uniqueSku(), "No form", "", "1.00", "2.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("dosageForm")));
		create(admin, json("", "No sku", "TABLET", "1.00", "2.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("sku")));
		create(admin, json(uniqueSku(), "No prices", "TABLET", "null", "null"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void returns409NamingTheSkuWhenSkuAlreadyExists() throws Exception {
		String admin = testUsers.adminBearer();
		String sku = uniqueSku();
		create(admin, json(sku, "First", "SYRUP", "1.00", "2.00")).andExpect(status().isCreated());

		create(admin, json(sku, "Second", "SYRUP", "1.00", "2.00"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value(containsString(sku)));
	}

	@Test
	void updateChangesFieldsAndAllowsKeepingOwnSku() throws Exception {
		String admin = testUsers.adminBearer();
		Medication medication = saveMedication("Old");

		update(admin, medication.getId(), json(medication.getSku(), "New", "SYRUP", "5.00", "9.90"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("New"))
				.andExpect(jsonPath("$.dosageForm").value("SYRUP"))
				.andExpect(jsonPath("$.purchasePrice").value(5))
				.andExpect(jsonPath("$.salePrice").value(9.9));
	}

	@Test
	void updateReturns409WhenSkuBelongsToAnotherMedicationAnd404ForUnknownId() throws Exception {
		String admin = testUsers.adminBearer();
		Medication first = saveMedication("First");
		Medication second = saveMedication("Second");

		update(admin, first.getId(), json(second.getSku(), "Taken", "TABLET", "1.00", "2.00"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString(second.getSku())));
		update(admin, 999999999L, json(uniqueSku(), "Ghost", "TABLET", "1.00", "2.00"))
				.andExpect(status().isNotFound());
		update(admin, first.getId(), json(first.getSku(), "Bad", "TABLET", "-1", "2.00"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void adminDeletesMedicationWith204AndItIsGone() throws Exception {
		String admin = testUsers.adminBearer();
		Medication medication = saveMedication("Disposable");

		mockMvc.perform(delete(BASE + "/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		mockMvc.perform(get(BASE + "/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete(BASE + "/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
	}

	@Test
	void returns409WhenDeletingAMedicationReferencedByAForeignKey() throws Exception {
		String admin = testUsers.adminBearer();
		Medication medication = saveMedication("Referenced");
		String table = "tmp_ref_" + UUID.randomUUID().toString().replace("-", "");
		jdbcTemplate.execute("create table " + table + " (id bigint primary key, medication_id bigint not null, "
				+ "constraint fk_" + table + " foreign key (medication_id) references medications(id))");
		try {
			jdbcTemplate.update("insert into " + table + " (id, medication_id) values (1, ?)", medication.getId());

			mockMvc.perform(delete(BASE + "/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, admin))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.status").value(409))
					.andExpect(jsonPath("$.message").value(containsString(medication.getSku())));

			assertThat(medicationRepository.findById(medication.getId())).isPresent();
		}
		finally {
			jdbcTemplate.execute("drop table " + table);
		}
	}

	@Test
	void listPaginatesAndFiltersByNameIgnoringCase() throws Exception {
		String admin = testUsers.adminBearer();
		String marker = "Zqx" + UUID.randomUUID().toString().substring(0, 6);
		saveMedication("Alpha " + marker);
		saveMedication("Beta " + marker.toUpperCase());
		saveMedication("Unrelated " + UUID.randomUUID());

		mockMvc.perform(get(BASE).param("name", marker.toLowerCase()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.page.totalElements").value(2));
		mockMvc.perform(get(BASE).param("name", marker).param("size", "1").param("page", "1")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.page.number").value(1))
				.andExpect(jsonPath("$.page.totalPages").value(2));
		mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.page.size").value(20));
	}

	@Test
	void vetCanReadButGets403OnPostPutAndDelete() throws Exception {
		String vet = testUsers.vetBearer();
		Medication medication = saveMedication("Vet read");

		mockMvc.perform(get(BASE + "/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(medication.getId()));
		mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, vet)).andExpect(status().isOk());

		create(vet, json(uniqueSku(), "Nope", "TABLET", "1.00", "2.00")).andExpect(status().isForbidden());
		update(vet, medication.getId(), json(medication.getSku(), "Nope", "TABLET", "1.00", "2.00"))
				.andExpect(status().isForbidden());
		mockMvc.perform(delete(BASE + "/" + medication.getId()).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());

		assertThat(medicationRepository.findById(medication.getId())).isPresent();
	}

	@Test
	void returns401OnEveryMedicationEndpointWithoutToken() throws Exception {
		String body = json(uniqueSku(), "Anon", "TABLET", "1.00", "2.00");

		mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE + "/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
		mockMvc.perform(put(BASE + "/1").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(BASE + "/1")).andExpect(status().isUnauthorized());
	}
}
