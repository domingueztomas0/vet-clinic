package com.tomas.vetclinic.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * HTTP-level checks of the own-role rule and of the cases where the last-admin rule must not trigger. The "only active
 * ADMIN" rejections are covered deterministically in {@link EmployeeServiceLastAdminTest}, because the shared test
 * database always holds several active admins.
 */
@SpringBootTest
@AutoConfigureMockMvc
class EmployeeAdminGuardIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private EmployeeRepository employeeRepository;

	private ResultActions updateEmployee(String bearer, Employee target, String fullName, String username, Role role)
			throws Exception {
		String specialization = role == Role.VET ? "\"General practice\"" : "null";
		String json = "{\"fullName\":\"" + fullName + "\",\"username\":\"" + username + "\",\"role\":\"" + role
				+ "\",\"specialization\":" + specialization + "}";
		return mockMvc.perform(put("/api/employees/" + target.getId()).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	void returns409AndKeepsTheRoleWhenAnAdminChangesTheirOwnRole() throws Exception {
		Employee admin = testUsers.createAdmin();
		testUsers.createAdmin();

		updateEmployee(testUsers.bearer(admin), admin, admin.getFullName(), admin.getUsername(), Role.VET)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value("An administrator cannot change their own role"));

		assertThat(employeeRepository.findById(admin.getId()).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
	}

	@Test
	void returns200WhenAnAdminDemotesAnotherAdminWhileTwoActiveAdminsExist() throws Exception {
		Employee admin = testUsers.createAdmin();
		Employee other = testUsers.createAdmin();

		updateEmployee(testUsers.bearer(admin), other, other.getFullName(), other.getUsername(), Role.VET)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("VET"));

		assertThat(employeeRepository.findById(other.getId()).orElseThrow().getRole()).isEqualTo(Role.VET);
	}

	@Test
	void returns200WhenAnAdminDeactivatesAnotherAdminWhileTwoActiveAdminsExist() throws Exception {
		Employee admin = testUsers.createAdmin();
		Employee other = testUsers.createAdmin();

		mockMvc.perform(delete("/api/employees/" + other.getId()).header(HttpHeaders.AUTHORIZATION,
				testUsers.bearer(admin)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));
	}

	@Test
	void returns200WhenAnAdminChangesTheirOwnUsernameAndFullName() throws Exception {
		Employee admin = testUsers.createAdmin();
		String newUsername = "renamed-" + admin.getUsername();

		updateEmployee(testUsers.bearer(admin), admin, "Renamed Admin", newUsername, Role.ADMIN)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Renamed Admin"))
				.andExpect(jsonPath("$.username").value(newUsername))
				.andExpect(jsonPath("$.role").value("ADMIN"))
				.andExpect(jsonPath("$.active").value(true));
	}

	@Test
	void countsOnlyActiveEmployeesOfTheGivenRole() {
		long before = employeeRepository.countByRoleAndActiveTrue(Role.ADMIN);

		testUsers.createAdmin();
		testUsers.create(Role.ADMIN, false);
		testUsers.createVet();

		assertThat(employeeRepository.countByRoleAndActiveTrue(Role.ADMIN)).isEqualTo(before + 1);
	}
}
