package com.tomas.vetclinic.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class EmployeeControllerTest {

	private static final String BASE = "/api/employees";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private EmployeeRepository employeeRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private static String unique(String prefix) {
		return prefix + "-" + UUID.randomUUID().toString().substring(0, 12);
	}

	private static String createJson(String fullName, String username, String password, String role,
			String specialization) {
		return "{\"fullName\":" + quote(fullName) + ",\"username\":" + quote(username) + ",\"password\":"
				+ quote(password) + ",\"role\":" + quote(role) + ",\"specialization\":" + quote(specialization) + "}";
	}

	private static String quote(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private ResultActions create(String adminBearer, String json) throws Exception {
		return mockMvc.perform(post(BASE).header(HttpHeaders.AUTHORIZATION, adminBearer)
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions login(String username, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
	}

	@Test
	void adminCreatesVetWhoCanThenLogIn() throws Exception {
		String username = unique("newvet");

		create(testUsers.adminBearer(), createJson("New Vet", username, "secret-pass", "VET", "Surgery"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.fullName").value("New Vet"))
				.andExpect(jsonPath("$.username").value(username))
				.andExpect(jsonPath("$.role").value("VET"))
				.andExpect(jsonPath("$.specialization").value("Surgery"))
				.andExpect(jsonPath("$.active").value(true))
				.andExpect(jsonPath("$.createdAt").isString());

		login(username, "secret-pass")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("VET"));
	}

	@Test
	void responsesNeverContainPasswordFields() throws Exception {
		String admin = testUsers.adminBearer();
		String username = unique("nopass");

		String created = create(admin, createJson("No Pass", username, "secret-pass", "VET", null))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		assertThat(created).doesNotContain("passwordHash").doesNotContain("password");
		Long id = employeeRepository.findByUsername(username).orElseThrow().getId();

		String single = mockMvc.perform(get(BASE + "/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(single).doesNotContain("passwordHash").doesNotContain("password");

		String list = mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(list).doesNotContain("passwordHash").doesNotContain("password");
	}

	@Test
	void returns400WithFieldDetailWhenFullNameIsBlank() throws Exception {
		create(testUsers.adminBearer(), createJson("  ", unique("blank"), "secret-pass", "VET", null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.details[?(@.field == 'fullName')]").isNotEmpty());
	}

	@Test
	void returns400WhenUsernameIsTooShortOrPasswordTooShortOrRoleMissing() throws Exception {
		create(testUsers.adminBearer(), createJson("Short", "ab", "short", null, null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("username")))
				.andExpect(jsonPath("$.details[*].field").value(hasItem("password")))
				.andExpect(jsonPath("$.details[*].field").value(hasItem("role")));
	}

	@Test
	void returns400WhenAdminHasSpecialization() throws Exception {
		create(testUsers.adminBearer(), createJson("An Admin", unique("adm"), "secret-pass", "ADMIN", "Surgery"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("specializationAllowed")));
	}

	@Test
	void returns409MentioningUsernameWhenUsernameAlreadyExists() throws Exception {
		String admin = testUsers.adminBearer();
		String username = unique("dup");
		create(admin, createJson("First", username, "secret-pass", "VET", null)).andExpect(status().isCreated());

		create(admin, createJson("Second", username, "secret-pass", "VET", null))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value(containsString("Username")));
	}

	@Test
	void returns404WhenEmployeeDoesNotExist() throws Exception {
		mockMvc.perform(get(BASE + "/999999999").header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void returns403OnEveryEmployeeEndpointForVetToken() throws Exception {
		String vet = testUsers.vetBearer();
		String json = createJson("X Y", unique("x"), "secret-pass", "VET", null);
		String updateJson = "{\"fullName\":\"X\",\"username\":\"abcd\",\"role\":\"VET\"}";

		mockMvc.perform(post(BASE).header(HttpHeaders.AUTHORIZATION, vet).contentType(MediaType.APPLICATION_JSON)
				.content(json)).andExpect(status().isForbidden());
		mockMvc.perform(get(BASE + "/1").header(HttpHeaders.AUTHORIZATION, vet)).andExpect(status().isForbidden());
		mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, vet)).andExpect(status().isForbidden());
		mockMvc.perform(put(BASE + "/1").header(HttpHeaders.AUTHORIZATION, vet)
				.contentType(MediaType.APPLICATION_JSON).content(updateJson)).andExpect(status().isForbidden());
		mockMvc.perform(delete(BASE + "/1").header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());
	}

	@Test
	void returns401OnEveryEmployeeEndpointWithoutToken() throws Exception {
		String json = createJson("X Y", unique("x"), "secret-pass", "VET", null);
		String updateJson = "{\"fullName\":\"X\",\"username\":\"abcd\",\"role\":\"VET\"}";

		mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE + "/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
		mockMvc.perform(put(BASE + "/1").contentType(MediaType.APPLICATION_JSON).content(updateJson))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(BASE + "/1")).andExpect(status().isUnauthorized());
	}

	@Test
	void deleteDeactivatesEmployeeWhoCanNoLongerLogInButRemainsReadable() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();

		mockMvc.perform(delete(BASE + "/" + vet.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));

		login(vet.getUsername(), TestUsers.PASSWORD).andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE + "/" + vet.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(vet.getId()))
				.andExpect(jsonPath("$.active").value(false));
	}

	@Test
	void returns409WhenAdminDeactivatesThemself() throws Exception {
		Employee admin = testUsers.createAdmin();

		mockMvc.perform(delete(BASE + "/" + admin.getId()).header(HttpHeaders.AUTHORIZATION, testUsers.bearer(admin)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409));

		assertThat(employeeRepository.findById(admin.getId()).orElseThrow().isActive()).isTrue();
	}

	@Test
	void updateChangesFieldsAndRehashesPasswordWhenGiven() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		String newUsername = unique("renamed");
		String json = "{\"fullName\":\"Renamed Vet\",\"username\":\"" + newUsername
				+ "\",\"password\":\"brand-new-pass\",\"role\":\"VET\",\"specialization\":\"Dermatology\"}";

		mockMvc.perform(put(BASE + "/" + vet.getId()).header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Renamed Vet"))
				.andExpect(jsonPath("$.username").value(newUsername))
				.andExpect(jsonPath("$.specialization").value("Dermatology"))
				.andExpect(content().string(org.hamcrest.Matchers.not(containsString("password"))));

		login(newUsername, "brand-new-pass").andExpect(status().isOk());
		login(newUsername, TestUsers.PASSWORD).andExpect(status().isUnauthorized());
	}

	@Test
	void updateWithoutPasswordKeepsCurrentPassword() throws Exception {
		String admin = testUsers.adminBearer();
		Employee vet = testUsers.createVet();
		String json = "{\"fullName\":\"Same Pass\",\"username\":\"" + vet.getUsername() + "\",\"role\":\"VET\"}";

		mockMvc.perform(put(BASE + "/" + vet.getId()).header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Same Pass"))
				.andExpect(jsonPath("$.specialization").doesNotExist());

		login(vet.getUsername(), TestUsers.PASSWORD).andExpect(status().isOk());
	}

	@Test
	void updateAllowsKeepingOwnUsernameButRejectsAnotherEmployeesUsername() throws Exception {
		String admin = testUsers.adminBearer();
		Employee first = testUsers.createVet();
		Employee second = testUsers.createVet();

		String sameUsername = "{\"fullName\":\"Kept\",\"username\":\"" + first.getUsername() + "\",\"role\":\"VET\"}";
		mockMvc.perform(put(BASE + "/" + first.getId()).header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(sameUsername)).andExpect(status().isOk());

		String takenUsername = "{\"fullName\":\"Taken\",\"username\":\"" + second.getUsername()
				+ "\",\"role\":\"VET\"}";
		mockMvc.perform(put(BASE + "/" + first.getId()).header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(takenUsername))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("Username")));
	}

	@Test
	void updateReturns404ForUnknownEmployeeAnd400ForBlankFullName() throws Exception {
		String admin = testUsers.adminBearer();
		String valid = "{\"fullName\":\"Ghost\",\"username\":\"ghost-user\",\"role\":\"VET\"}";
		mockMvc.perform(put(BASE + "/999999999").header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(valid)).andExpect(status().isNotFound());

		Employee vet = testUsers.createVet();
		String blank = "{\"fullName\":\"\",\"username\":\"" + vet.getUsername() + "\",\"role\":\"VET\"}";
		mockMvc.perform(put(BASE + "/" + vet.getId()).header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(blank))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[?(@.field == 'fullName')]").isNotEmpty());
	}

	@Test
	void updateCanReactivateButAdminCannotDeactivateThemselfThroughPut() throws Exception {
		String admin = testUsers.adminBearer();
		Employee inactive = testUsers.create(Role.VET, false);
		String reactivate = "{\"fullName\":\"Back\",\"username\":\"" + inactive.getUsername()
				+ "\",\"role\":\"VET\",\"active\":true}";
		mockMvc.perform(put(BASE + "/" + inactive.getId()).header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(reactivate))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(true));

		Employee self = testUsers.createAdmin();
		String deactivateSelf = "{\"fullName\":\"Me\",\"username\":\"" + self.getUsername()
				+ "\",\"role\":\"ADMIN\",\"active\":false}";
		mockMvc.perform(put(BASE + "/" + self.getId()).header(HttpHeaders.AUTHORIZATION, testUsers.bearer(self))
				.contentType(MediaType.APPLICATION_JSON).content(deactivateSelf))
				.andExpect(status().isConflict());
	}

	@Test
	void listFiltersByRoleAndActiveAndPaginates() throws Exception {
		String admin = testUsers.adminBearer();
		String marker = unique("lst");
		Employee activeVet = employeeRepository.save(new Employee(marker + " active", Role.VET, null,
				unique("lv"), passwordEncoder.encode(TestUsers.PASSWORD), true));
		Employee inactiveVet = employeeRepository.save(new Employee(marker + " inactive", Role.VET, null,
				unique("lv"), passwordEncoder.encode(TestUsers.PASSWORD), false));
		Employee adminEmployee = employeeRepository.save(new Employee(marker + " admin", Role.ADMIN, null,
				unique("la"), passwordEncoder.encode(TestUsers.PASSWORD), true));

		mockMvc.perform(get(BASE).param("role", "VET").param("active", "false").param("size", "100")
				.param("sort", "id,desc")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id").value(hasItem(inactiveVet.getId().intValue())))
				.andExpect(jsonPath("$.content[?(@.id == " + activeVet.getId() + ")]").isEmpty())
				.andExpect(jsonPath("$.content[?(@.id == " + adminEmployee.getId() + ")]").isEmpty())
				.andExpect(jsonPath("$.content[?(@.role != 'VET')]").isEmpty())
				.andExpect(jsonPath("$.content[?(@.active != false)]").isEmpty());

		mockMvc.perform(get(BASE).param("role", "ADMIN").param("size", "100").param("sort", "id,desc")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id").value(hasItem(adminEmployee.getId().intValue())))
				.andExpect(jsonPath("$.content[?(@.role != 'ADMIN')]").isEmpty());

		mockMvc.perform(get(BASE).param("active", "true").param("size", "100").param("sort", "id,desc")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id").value(hasItem(activeVet.getId().intValue())))
				.andExpect(jsonPath("$.content[?(@.id == " + inactiveVet.getId() + ")]").isEmpty());

		mockMvc.perform(get(BASE).param("size", "1").param("page", "0").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.page.size").value(1))
				.andExpect(jsonPath("$.page.number").value(0))
				.andExpect(jsonPath("$.page.totalElements").isNumber())
				.andExpect(jsonPath("$.page.totalPages").isNumber());
	}

	@Test
	void listUsesStablePageJsonShapeWithoutSpringDataWarning(CapturedOutput output) throws Exception {
		mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content").isArray())
				.andExpect(jsonPath("$.page.size").value(20))
				.andExpect(jsonPath("$.page.number").value(0))
				.andExpect(jsonPath("$.page.totalElements").isNumber())
				.andExpect(jsonPath("$.page.totalPages").isNumber())
				.andExpect(jsonPath("$.totalElements").doesNotExist());

		assertThat(output.getAll()).doesNotContain("PageImpl");
	}

	@Test
	void returns400WhenRoleFilterIsInvalid() throws Exception {
		mockMvc.perform(get(BASE).param("role", "JANITOR").header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isBadRequest());
	}

	@Test
	void persistedPasswordIsHashedNotPlain() throws Exception {
		String username = unique("hash");
		create(testUsers.adminBearer(), createJson("Hash Check", username, "secret-pass", "VET", null))
				.andExpect(status().isCreated());

		Employee stored = employeeRepository.findByUsername(username).orElseThrow();
		assertThat(stored.getPasswordHash()).isNotEqualTo("secret-pass");
		assertThat(passwordEncoder.matches("secret-pass", stored.getPasswordHash())).isTrue();
	}
}
