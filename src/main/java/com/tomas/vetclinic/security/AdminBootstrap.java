package com.tomas.vetclinic.security;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.EmployeeRole;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the default ADMIN at startup when the clinic has no employees yet, so the system can be bootstrapped.
 */
@Component
@ConditionalOnProperty(name = "app.bootstrap.admin.enabled", havingValue = "true")
public class AdminBootstrap implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

	private final EmployeeRepository employeeRepository;
	private final PasswordEncoder passwordEncoder;
	private final String username;
	private final String password;
	private final String fullName;

	public AdminBootstrap(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder,
			@Value("${app.bootstrap.admin.username}") String username,
			@Value("${app.bootstrap.admin.password}") String password,
			@Value("${app.bootstrap.admin.full-name}") String fullName) {
		this.employeeRepository = employeeRepository;
		this.passwordEncoder = passwordEncoder;
		this.username = username;
		this.password = password;
		this.fullName = fullName;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		if (employeeRepository.count() > 0) {
			return;
		}
		employeeRepository.save(
				new Employee(fullName, EmployeeRole.ADMIN, null, username, passwordEncoder.encode(password)));
		log.info("No employees found: created the default ADMIN '{}'", username);
	}
}
