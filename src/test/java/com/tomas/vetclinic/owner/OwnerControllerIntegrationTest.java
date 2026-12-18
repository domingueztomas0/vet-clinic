package com.tomas.vetclinic.owner;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class OwnerControllerIntegrationTest {

	private static final AtomicLong PHONE_SEQUENCE = new AtomicLong(600_000_000L);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void adminCreatesAndReadsOwner() throws Exception {
		String admin = testUsers.adminBearer();
		String phone = uniquePhone();

		long id = createOwnerId(admin, "Ann Smith", phone, "ann@example.com");

		mockMvc.perform(get("/api/owners/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.fullName").value("Ann Smith"))
				.andExpect(jsonPath("$.phone").value(phone))
				.andExpect(jsonPath("$.email").value("ann@example.com"));
	}

	@Test
	void acceptsOwnerWithoutEmail() throws Exception {
		createOwner(testUsers.adminBearer(), "No Mail", uniquePhone(), null)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.email").doesNotExist());
	}

	@Test
	void returns400WithFieldDetailForBlankFullName() throws Exception {
		createOwner(testUsers.adminBearer(), "  ", uniquePhone(), null)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("fullName")));
	}

	@Test
	void returns400ForBlankPhoneInvalidPhoneAndInvalidEmail() throws Exception {
		String admin = testUsers.adminBearer();
		createOwner(admin, "Ann", "", null)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("phone")));
		createOwner(admin, "Ann", "abc-not-a-phone", null)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("phone")));
		createOwner(admin, "Ann", uniquePhone(), "not-an-email")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("email")));
	}

	@Test
	void returns409WithClearMessageForDuplicatePhone() throws Exception {
		String admin = testUsers.adminBearer();
		String phone = uniquePhone();
		createOwnerId(admin, "First", phone, null);

		createOwner(admin, "Second", phone, null)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message", containsString("already registered")));
	}

	@Test
	void returns409ForDuplicatePhoneOfSoftDeletedOwner() throws Exception {
		String admin = testUsers.adminBearer();
		String phone = uniquePhone();
		long id = createOwnerId(admin, "Gone", phone, null);
		mockMvc.perform(delete("/api/owners/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		createOwner(admin, "Again", phone, null).andExpect(status().isConflict());
	}

	@Test
	void returns409WhenUpdatingToPhoneOfAnotherOwner() throws Exception {
		String admin = testUsers.adminBearer();
		String taken = uniquePhone();
		createOwnerId(admin, "Holder", taken, null);
		long id = createOwnerId(admin, "Other", uniquePhone(), null);

		updateOwner(admin, id, "Other", taken, null).andExpect(status().isConflict());
	}

	@Test
	void updateChangesFieldsAndAllowsKeepingOwnPhone() throws Exception {
		String admin = testUsers.adminBearer();
		String phone = uniquePhone();
		long id = createOwnerId(admin, "Old Name", phone, null);

		updateOwner(admin, id, "New Name", phone, "new@example.com")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("New Name"))
				.andExpect(jsonPath("$.phone").value(phone))
				.andExpect(jsonPath("$.email").value("new@example.com"));
	}

	@Test
	void returns404WhenUpdatingMissingOwner() throws Exception {
		updateOwner(testUsers.adminBearer(), 999_999L, "Nobody", uniquePhone(), null)
				.andExpect(status().isNotFound());
	}

	@Test
	void deletedOwnerIsAbsentFromListAndGetByIdReturns404() throws Exception {
		String admin = testUsers.adminBearer();
		long kept = createOwnerId(admin, "Kept", uniquePhone(), null);
		long removed = createOwnerId(admin, "Removed", uniquePhone(), null);

		mockMvc.perform(delete("/api/owners/" + removed).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/owners").param("size", "1000").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem((int) kept)))
				.andExpect(jsonPath("$.content[*].id", not(hasItem((int) removed))));
		mockMvc.perform(get("/api/owners/" + removed).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/owners/" + removed).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
	}

	@Test
	void vetCanReadButGets403OnWrites() throws Exception {
		String admin = testUsers.adminBearer();
		String vet = testUsers.vetBearer();
		long id = createOwnerId(admin, "Readable", uniquePhone(), null);

		mockMvc.perform(get("/api/owners/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/owners").header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		createOwner(vet, "Blocked", uniquePhone(), null)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));
		updateOwner(vet, id, "Blocked", uniquePhone(), null).andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/owners/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());
	}

	@Test
	void returns401OnEveryOwnerEndpointWithoutToken() throws Exception {
		mockMvc.perform(get("/api/owners")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/owners/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/owners").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(put("/api/owners/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/owners/1")).andExpect(status().isUnauthorized());
	}

	private long createOwnerId(String bearer, String fullName, String phone, String email) throws Exception {
		String body = createOwner(bearer, fullName, phone, email)
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		JsonNode node = objectMapper.readTree(body);
		return node.get("id").asLong();
	}

	private ResultActions createOwner(String bearer, String fullName, String phone, String email) throws Exception {
		return mockMvc.perform(post("/api/owners").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body(fullName, phone, email)));
	}

	private ResultActions updateOwner(String bearer, long id, String fullName, String phone, String email)
			throws Exception {
		return mockMvc.perform(put("/api/owners/" + id).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body(fullName, phone, email)));
	}

	private String body(String fullName, String phone, String email) {
		Map<String, Object> map = new java.util.HashMap<>();
		map.put("fullName", fullName);
		map.put("phone", phone);
		map.put("email", email);
		return objectMapper.writeValueAsString(map);
	}

	private String uniquePhone() {
		return "+" + PHONE_SEQUENCE.incrementAndGet();
	}
}
