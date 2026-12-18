package com.tomas.vetclinic.catalog;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class MedicationControllerIntegrationTest {

	private static final AtomicLong SEQUENCE = new AtomicLong();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void adminCreatesReadsUpdatesAndDeletesMedication() throws Exception {
		String admin = testUsers.adminBearer();
		String sku = uniqueSku();

		long id = createId(admin, sku, "Amoxicillin", "TABLET", "4.00", "10.00");

		mockMvc.perform(get("/api/medications/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sku").value(sku))
				.andExpect(jsonPath("$.name").value("Amoxicillin"))
				.andExpect(jsonPath("$.dosageForm").value("TABLET"))
				.andExpect(jsonPath("$.purchasePrice").value(4.00))
				.andExpect(jsonPath("$.salePrice").value(10.00));

		send(put("/api/medications/" + id), admin, sku, "Amoxicillin 500", "CAPSULE", "5.00", "12.50")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Amoxicillin 500"))
				.andExpect(jsonPath("$.dosageForm").value("CAPSULE"))
				.andExpect(jsonPath("$.salePrice").value(12.50));

		mockMvc.perform(delete("/api/medications/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/medications/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/medications/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
	}

	@Test
	void listIsPaginatedAndFiltersByNameContainsIgnoringCase() throws Exception {
		String admin = testUsers.adminBearer();
		String marker = "Mq" + SEQUENCE.incrementAndGet() + "x";
		long match = createId(admin, uniqueSku(), "Super " + marker.toUpperCase() + " Syrup", "SYRUP", "1.00", "2.00");
		long other = createId(admin, uniqueSku(), "Unrelated", "SYRUP", "1.00", "2.00");

		mockMvc.perform(get("/api/medications").param("name", marker.toLowerCase())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem((int) match)))
				.andExpect(jsonPath("$.content[*].id", not(hasItem((int) other))));
		mockMvc.perform(get("/api/medications").param("size", "1000").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem((int) other)));
	}

	@Test
	void returns409ForDuplicateSkuOnCreateAndUpdate() throws Exception {
		String admin = testUsers.adminBearer();
		String taken = uniqueSku();
		createId(admin, taken, "First", null, "1.00", "2.00");

		create(admin, taken, "Second", null, "1.00", "2.00")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message", containsString("already in use")));

		long id = createId(admin, uniqueSku(), "Other", null, "1.00", "2.00");
		send(put("/api/medications/" + id), admin, taken, "Other", null, "1.00", "2.00")
				.andExpect(status().isConflict());
	}

	@Test
	void returns400ForBlankNameAndNegativePrices() throws Exception {
		String admin = testUsers.adminBearer();
		create(admin, uniqueSku(), " ", null, "1.00", "2.00")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("name")));
		create(admin, uniqueSku(), "Negative sale", null, "1.00", "-2.00")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("salePrice")));
		create(admin, uniqueSku(), "Negative purchase", null, "-1.00", "2.00")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("purchasePrice")));
		create(admin, "", "No sku", null, "1.00", "2.00")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("sku")));
	}

	@Test
	void vetCanReadButGets403OnWrites() throws Exception {
		String admin = testUsers.adminBearer();
		String vet = testUsers.vetBearer();
		long id = createId(admin, uniqueSku(), "Readable", null, "1.00", "2.00");

		mockMvc.perform(get("/api/medications/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/medications").header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		create(vet, uniqueSku(), "Blocked", null, "1.00", "2.00").andExpect(status().isForbidden());
		send(put("/api/medications/" + id), vet, uniqueSku(), "Blocked", null, "1.00", "2.00")
				.andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/medications/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());
	}

	@Test
	void returns401OnEveryMedicationEndpointWithoutToken() throws Exception {
		mockMvc.perform(get("/api/medications")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/medications/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/medications").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(put("/api/medications/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/medications/1")).andExpect(status().isUnauthorized());
	}

	private long createId(String bearer, String sku, String name, String form, String purchase, String sale)
			throws Exception {
		String body = create(bearer, sku, name, form, purchase, sale)
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(body).get("id").asLong();
	}

	private ResultActions create(String bearer, String sku, String name, String form, String purchase, String sale)
			throws Exception {
		return send(post("/api/medications"), bearer, sku, name, form, purchase, sale);
	}

	private ResultActions send(MockHttpServletRequestBuilder builder, String bearer, String sku, String name,
			String form, String purchase, String sale) throws Exception {
		Map<String, Object> map = new HashMap<>();
		map.put("sku", sku);
		map.put("name", name);
		map.put("dosageForm", form);
		map.put("purchasePrice", new BigDecimal(purchase));
		map.put("salePrice", new BigDecimal(sale));
		return mockMvc.perform(builder.header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(map)));
	}

	private String uniqueSku() {
		return "MED-" + SEQUENCE.incrementAndGet();
	}
}
