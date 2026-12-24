package com.tomas.vetclinic.security;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.Role;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the default ADMIN at startup, only when no employee exists, so the system can be bootstrapped.
 */
@Component
public class DefaultAdminSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DefaultAdminSeeder.class);

	private final EmployeeRepository employeeRepository;
	private final PasswordEncoder passwordEncoder;
	private final BootstrapProperties properties;

	public DefaultAdminSeeder(EmployeeRepository employeeRepository, PasswordEncoder passwordEncoder,
			BootstrapProperties properties) {
		this.employeeRepository = employeeRepository;
		this.passwordEncoder = passwordEncoder;
		this.properties = properties;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		if (employeeRepository.count() > 0) {
			return;
		}
		Employee admin = new Employee(properties.fullName(), Role.ADMIN, null, properties.username(),
				passwordEncoder.encode(properties.password()), true);
		employeeRepository.save(admin);
		log.info("No employees found: created default ADMIN '{}'", properties.username());
	}
}
