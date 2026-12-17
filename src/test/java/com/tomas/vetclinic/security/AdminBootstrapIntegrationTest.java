package com.tomas.vetclinic.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.EmployeeRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Runs with the bootstrap enabled and its own in-memory database, so that it starts with no employees.
 */
@SpringBootTest(properties = {
		"app.bootstrap.admin.enabled=true",
		"app.bootstrap.admin.username=seeded-admin",
		"app.bootstrap.admin.password=seeded-password-1",
		"spring.datasource.url=jdbc:h2:mem:bootstrap-test;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminBootstrapIntegrationTest {

	@Autowired
	private EmployeeRepository employeeRepository;

	@Autowired
	private AdminBootstrap adminBootstrap;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void createsDefaultAdminWithHashedPasswordAtStartup() {
		Employee admin = employeeRepository.findByUsername("seeded-admin").orElseThrow();

		assertThat(admin.getRole()).isEqualTo(EmployeeRole.ADMIN);
		assertThat(admin.isActive()).isTrue();
		assertThat(admin.getPasswordHash()).isNotEqualTo("seeded-password-1").startsWith("$2");
		assertThat(passwordEncoder.matches("seeded-password-1", admin.getPasswordHash())).isTrue();
	}

	@Test
	void doesNotCreateAnotherEmployeeWhenOneAlreadyExists() {
		long before = employeeRepository.count();

		adminBootstrap.run(new DefaultApplicationArguments());

		assertThat(employeeRepository.count()).isEqualTo(before);
	}

	@Test
	void seededAdminCanLogIn() throws Exception {
		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"seeded-admin\",\"password\":\"seeded-password-1\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("ADMIN"));
	}
}
