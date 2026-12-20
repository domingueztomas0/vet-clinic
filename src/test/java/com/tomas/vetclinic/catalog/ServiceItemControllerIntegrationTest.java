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

import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class ServiceItemControllerIntegrationTest {

	private static final AtomicLong SEQUENCE = new AtomicLong();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void adminCreatesReadsUpdatesAndDeletesService() throws Exception {
		String admin = testUsers.adminBearer();
		String code = uniqueCode();

		long id = createId(admin, code, "Vaccination", 15, "50.00");

		mockMvc.perform(get("/api/services/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value(code))
				.andExpect(jsonPath("$.name").value("Vaccination"))
				.andExpect(jsonPath("$.durationMinutes").value(15))
				.andExpect(jsonPath("$.price").value(50.00));

		send(put("/api/services/" + id), admin, code, "Vaccination Plus", 20, "80.00")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Vaccination Plus"))
				.andExpect(jsonPath("$.durationMinutes").value(20))
				.andExpect(jsonPath("$.price").value(80.00));

		mockMvc.perform(delete("/api/services/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/services/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/services/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
	}

	@Test
	void listIsPaginatedAndFiltersByNameContainsIgnoringCase() throws Exception {
		String admin = testUsers.adminBearer();
		String marker = "Zq" + SEQUENCE.incrementAndGet() + "x";
		long match = createId(admin, uniqueCode(), "Deep " + marker.toUpperCase() + " Clean", 30, "10.00");
		long other = createId(admin, uniqueCode(), "Something else", 30, "10.00");

		mockMvc.perform(get("/api/services").param("name", marker.toLowerCase())
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem((int) match)))
				.andExpect(jsonPath("$.content[*].id", not(hasItem((int) other))));
		mockMvc.perform(get("/api/services").param("size", "1000").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem((int) other)));
	}

	@Test
	void returns409ForDuplicateCodeOnCreateAndUpdate() throws Exception {
		String admin = testUsers.adminBearer();
		String taken = uniqueCode();
		createId(admin, taken, "First", 10, "5.00");

		create(admin, taken, "Second", 10, "5.00")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message", containsString("already in use")));

		long id = createId(admin, uniqueCode(), "Other", 10, "5.00");
		send(put("/api/services/" + id), admin, taken, "Other", 10, "5.00").andExpect(status().isConflict());
	}

	@Test
	void returns400ForBlankNameNegativePriceAndInvalidDuration() throws Exception {
		String admin = testUsers.adminBearer();
		create(admin, uniqueCode(), " ", 10, "5.00")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("name")));
		create(admin, uniqueCode(), "Negative", 10, "-0.01")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("price")));
		create(admin, uniqueCode(), "Zero minutes", 0, "5.00")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("durationMinutes")));
		create(admin, "", "No code", 10, "5.00")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("code")));
	}

	@Test
	void acceptsFreeServiceWithZeroPrice() throws Exception {
		create(testUsers.adminBearer(), uniqueCode(), "Free check", 5, "0.00").andExpect(status().isCreated());
	}

	@Test
	void vetCanReadButGets403OnWrites() throws Exception {
		String admin = testUsers.adminBearer();
		String vet = testUsers.vetBearer();
		long id = createId(admin, uniqueCode(), "Readable", 10, "5.00");

		mockMvc.perform(get("/api/services/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/services").header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		create(vet, uniqueCode(), "Blocked", 10, "5.00").andExpect(status().isForbidden());
		send(put("/api/services/" + id), vet, uniqueCode(), "Blocked", 10, "5.00")
				.andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/services/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());
	}

	@Test
	void returns401OnEveryServiceEndpointWithoutToken() throws Exception {
		mockMvc.perform(get("/api/services")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/services/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/services").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(put("/api/services/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/services/1")).andExpect(status().isUnauthorized());
	}

	private long createId(String bearer, String code, String name, int minutes, String price) throws Exception {
		String body = create(bearer, code, name, minutes, price)
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(body).get("id").asLong();
	}

	private ResultActions create(String bearer, String code, String name, int minutes, String price)
			throws Exception {
		return send(post("/api/services"), bearer, code, name, minutes, price);
	}

	private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder,
			String bearer, String code, String name, int minutes, String price) throws Exception {
		Map<String, Object> map = new HashMap<>();
		map.put("code", code);
		map.put("name", name);
		map.put("durationMinutes", minutes);
		map.put("price", new java.math.BigDecimal(price));
		return mockMvc.perform(builder.header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(map)));
	}

	private String uniqueCode() {
		return "SRV-" + SEQUENCE.incrementAndGet();
	}
}
