package com.tomas.vetclinic.employee;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class EmployeeControllerIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private EmployeeRepository employeeRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void adminCreatesVetAndNewVetCanLogIn() throws Exception {
		String admin = testUsers.adminBearer();
		String username = uniqueUsername();

		createEmployee(admin, username, "Secret123", "VET", "Surgery")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.username").value(username))
				.andExpect(jsonPath("$.role").value("VET"))
				.andExpect(jsonPath("$.specialization").value("Surgery"))
				.andExpect(jsonPath("$.active").value(true));

		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("username", username, "password", "Secret123"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("VET"));
	}

	@Test
	void storesCreatedEmployeePasswordAsBcryptHash() throws Exception {
		String username = uniqueUsername();
		createEmployee(testUsers.adminBearer(), username, "Secret123", "ADMIN", null)
				.andExpect(status().isCreated());

		Employee stored = employeeRepository.findByUsername(username).orElseThrow();
		assertThat(stored.getPasswordHash()).isNotEqualTo("Secret123");
		assertThat(passwordEncoder.matches("Secret123", stored.getPasswordHash())).isTrue();
	}

	@Test
	void returns400WithFieldDetailForBlankFullName() throws Exception {
		createEmployee(testUsers.adminBearer(), uniqueUsername(), "Secret123", "VET", null, "  ")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.details[*].field", hasItem("fullName")));
	}

	@Test
	void returns400ForShortUsernameShortPasswordAndMissingRole() throws Exception {
		Map<String, Object> body = Map.of("fullName", "Ann", "username", "ab", "password", "short");
		mockMvc.perform(post("/api/employees").header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer())
				.contentType(MediaType.APPLICATION_JSON).content(json(body)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("username")))
				.andExpect(jsonPath("$.details[*].field", hasItem("password")))
				.andExpect(jsonPath("$.details[*].field", hasItem("role")));
	}

	@Test
	void returns400WhenSpecializationIsGivenForAdmin() throws Exception {
		createEmployee(testUsers.adminBearer(), uniqueUsername(), "Secret123", "ADMIN", "Surgery")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details", hasSize(1)));
	}

	@Test
	void returns409ForDuplicateUsername() throws Exception {
		String admin = testUsers.adminBearer();
		String username = uniqueUsername();
		createEmployee(admin, username, "Secret123", "VET", null).andExpect(status().isCreated());

		createEmployee(admin, username, "Secret123", "VET", null)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message", containsString(username)));
	}

	@Test
	void returns409WhenUpdatingToUsernameOfAnotherEmployee() throws Exception {
		String admin = testUsers.adminBearer();
		Employee other = testUsers.createVet();
		Employee target = testUsers.createVet();

		updateEmployee(admin, target.getId(), other.getUsername(), null, "VET", null)
				.andExpect(status().isConflict());
	}

	@Test
	void vetTokenGets403OnEveryEmployeeEndpoint() throws Exception {
		String vet = testUsers.vetBearer();
		Employee target = testUsers.createVet();
		String id = String.valueOf(target.getId());
		String body = json(Map.of("fullName", "X Y", "username", "someone1", "password", "Secret123",
				"role", "VET"));

		mockMvc.perform(post("/api/employees").header(HttpHeaders.AUTHORIZATION, vet)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/employees/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/employees").header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));
		mockMvc.perform(put("/api/employees/" + id).header(HttpHeaders.AUTHORIZATION, vet)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/employees/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());
	}

	@Test
	void returns401OnEveryEmployeeEndpointWithoutToken() throws Exception {
		mockMvc.perform(post("/api/employees").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/employees/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/employees")).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401));
		mockMvc.perform(put("/api/employees/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/employees/1")).andExpect(status().isUnauthorized());
	}

	@Test
	void deleteDeactivatesEmployeeBlocksLoginAndKeepsRecordReadable() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();

		mockMvc.perform(delete("/api/employees/" + vet.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("username", vet.getUsername(), "password", TestUsers.PASSWORD))))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/employees/" + vet.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));
		assertThat(employeeRepository.findById(vet.getId()).orElseThrow().isActive()).isFalse();
	}

	@Test
	void returns409WhenAdminDeactivatesThemself() throws Exception {
		Employee admin = testUsers.createAdmin();

		mockMvc.perform(delete("/api/employees/" + admin.getId())
				.header(HttpHeaders.AUTHORIZATION, testUsers.bearer(admin)))
				.andExpect(status().isConflict());

		assertThat(employeeRepository.findById(admin.getId()).orElseThrow().isActive()).isTrue();
	}

	@Test
	void responsesNeverContainPasswordOrHash() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();

		createEmployee(admin, uniqueUsername(), "Secret123", "VET", null)
				.andExpect(content().string(not(containsString("assword"))));
		mockMvc.perform(get("/api/employees/" + vet.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.passwordHash").doesNotExist())
				.andExpect(jsonPath("$.password").doesNotExist())
				.andExpect(content().string(not(containsString("assword"))));
		mockMvc.perform(get("/api/employees").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(content().string(not(containsString("assword"))));
	}

	@Test
	void listFiltersByRoleAndActive() throws Exception {
		String admin = testUsers.adminBearer();
		Employee inactiveVet = testUsers.createEmployee(EmployeeRole.VET, false);
		Employee activeVet = testUsers.createVet();

		String inactiveBody = mockMvc.perform(get("/api/employees?active=false&role=VET&size=200")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		JsonNode inactive = objectMapper.readTree(inactiveBody).get("content");
		assertThat(ids(inactive)).contains(inactiveVet.getId()).doesNotContain(activeVet.getId());
		inactive.forEach(n -> {
			assertThat(n.get("active").asBoolean()).isFalse();
			assertThat(n.get("role").asString()).isEqualTo("VET");
		});

		String adminsBody = mockMvc.perform(get("/api/employees?role=ADMIN&size=200")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		objectMapper.readTree(adminsBody).get("content")
				.forEach(n -> assertThat(n.get("role").asString()).isEqualTo("ADMIN"));
	}

	@Test
	void listIsPaginated() throws Exception {
		String admin = testUsers.adminBearer();
		testUsers.createVet();
		testUsers.createVet();

		mockMvc.perform(get("/api/employees?size=1&page=0").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.page.totalElements").isNumber());
	}

	@Test
	void updateChangesFieldsAndKeepsPasswordWhenNoneGiven() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		String newUsername = uniqueUsername();

		updateEmployee(admin, vet.getId(), newUsername, null, "VET", "Dermatology")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username").value(newUsername))
				.andExpect(jsonPath("$.specialization").value("Dermatology"));

		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("username", newUsername, "password", TestUsers.PASSWORD))))
				.andExpect(status().isOk());
	}

	@Test
	void updateRehashesPasswordWhenGiven() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();

		updateEmployee(admin, vet.getId(), vet.getUsername(), "NewSecret456", "VET", null)
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("username", vet.getUsername(), "password", "NewSecret456"))))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("username", vet.getUsername(), "password", TestUsers.PASSWORD))))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void returns404ForUnknownEmployee() throws Exception {
		String admin = testUsers.adminBearer();

		mockMvc.perform(get("/api/employees/999999").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/employees/999999").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		updateEmployee(admin, 999999L, uniqueUsername(), null, "VET", null)
				.andExpect(status().isNotFound());
	}

	private ResultActions createEmployee(String bearer, String username, String password, String role,
			String specialization) throws Exception {
		return createEmployee(bearer, username, password, role, specialization, "Jane Doe");
	}

	private ResultActions createEmployee(String bearer, String username, String password, String role,
			String specialization, String fullName) throws Exception {
		Map<String, Object> body = new java.util.HashMap<>();
		body.put("fullName", fullName);
		body.put("username", username);
		body.put("password", password);
		body.put("role", role);
		body.put("specialization", specialization);
		return mockMvc.perform(post("/api/employees").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(json(body)));
	}

	private ResultActions updateEmployee(String bearer, Long id, String username, String password, String role,
			String specialization) throws Exception {
		Map<String, Object> body = new java.util.HashMap<>();
		body.put("fullName", "Updated Name");
		body.put("username", username);
		body.put("password", password);
		body.put("role", role);
		body.put("specialization", specialization);
		return mockMvc.perform(put("/api/employees/" + id).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(json(body)));
	}

	private java.util.List<Long> ids(JsonNode content) {
		java.util.List<Long> ids = new java.util.ArrayList<>();
		content.forEach(n -> ids.add(n.get("id").asLong()));
		return ids;
	}

	private String json(Object value) {
		return objectMapper.writeValueAsString(value);
	}

	private String uniqueUsername() {
		return "user-" + java.util.UUID.randomUUID().toString().substring(0, 8);
	}
}
