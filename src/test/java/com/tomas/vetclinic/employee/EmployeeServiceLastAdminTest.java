package com.tomas.vetclinic.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.tomas.vetclinic.common.BusinessRuleException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Service-level tests of the last-admin and own-role rules, with a mocked repository so the "only active ADMIN"
 * condition is deterministic (the shared test database always holds many admins).
 */
class EmployeeServiceLastAdminTest {

	private static final Long TARGET_ID = 10L;
	private static final Long OTHER_ADMIN_ID = 99L;

	private EmployeeRepository repository;
	private EmployeeService service;

	@BeforeEach
	void setUp() {
		repository = mock(EmployeeRepository.class);
		service = new EmployeeService(repository, mock(PasswordEncoder.class));
		when(repository.saveAndFlush(any(Employee.class))).thenAnswer(invocation -> invocation.getArgument(0));
	}

	private Employee target(Role role, boolean active) {
		Employee employee = new Employee("Target", role, null, "target", "hash", active);
		when(repository.findById(TARGET_ID)).thenReturn(Optional.of(employee));
		return employee;
	}

	private void activeAdmins(long count) {
		when(repository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(count);
	}

	private static UpdateEmployeeRequest update(String fullName, String username, Role role, Boolean active) {
		String specialization = role == Role.VET ? "General practice" : null;
		return new UpdateEmployeeRequest(fullName, username, null, role, specialization, active);
	}

	@Test
	void returns409WhenDemotingTheOnlyActiveAdminViaUpdate() {
		Employee admin = target(Role.ADMIN, true);
		activeAdmins(1);

		assertThatThrownBy(() -> service.update(TARGET_ID, update("Target", "target", Role.VET, null), OTHER_ADMIN_ID))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("last active administrator");

		assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
		verify(repository, never()).saveAndFlush(any(Employee.class));
	}

	@Test
	void returns409WhenDeactivatingTheOnlyActiveAdminViaUpdate() {
		Employee admin = target(Role.ADMIN, true);
		activeAdmins(1);

		assertThatThrownBy(() -> service.update(TARGET_ID, update("Target", "target", Role.ADMIN, false), OTHER_ADMIN_ID))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("last active administrator");

		assertThat(admin.isActive()).isTrue();
		verify(repository, never()).saveAndFlush(any(Employee.class));
	}

	@Test
	void returns409WhenDeactivatingTheOnlyActiveAdminViaDelete() {
		Employee admin = target(Role.ADMIN, true);
		activeAdmins(1);

		assertThatThrownBy(() -> service.deactivate(TARGET_ID, OTHER_ADMIN_ID))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("last active administrator");

		assertThat(admin.isActive()).isTrue();
		verify(repository, never()).saveAndFlush(any(Employee.class));
	}

	@Test
	void demotesAnAdminWhenAnotherActiveAdminRemains() {
		Employee admin = target(Role.ADMIN, true);
		activeAdmins(2);

		Employee result = service.update(TARGET_ID, update("Target", "target", Role.VET, null), OTHER_ADMIN_ID);

		assertThat(result).isSameAs(admin);
		assertThat(admin.getRole()).isEqualTo(Role.VET);
	}

	@Test
	void deactivatesAnAdminViaDeleteWhenAnotherActiveAdminRemains() {
		Employee admin = target(Role.ADMIN, true);
		activeAdmins(2);

		service.deactivate(TARGET_ID, OTHER_ADMIN_ID);

		assertThat(admin.isActive()).isFalse();
	}

	@Test
	void returns409WhenAnAdminChangesTheirOwnRole() {
		Employee admin = target(Role.ADMIN, true);
		activeAdmins(2);

		assertThatThrownBy(() -> service.update(TARGET_ID, update("Target", "target", Role.VET, null), TARGET_ID))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("own role");

		assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
		verify(repository, never()).saveAndFlush(any(Employee.class));
	}

	@Test
	void allowsTheOnlyAdminToChangeTheirOwnUsernameAndFullName() {
		Employee admin = target(Role.ADMIN, true);
		activeAdmins(1);

		service.update(TARGET_ID, update("Renamed", "renamed", Role.ADMIN, null), TARGET_ID);

		assertThat(admin.getFullName()).isEqualTo("Renamed");
		assertThat(admin.getUsername()).isEqualTo("renamed");
		assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
		assertThat(admin.isActive()).isTrue();
	}

	@Test
	void keepsTheSelfDeactivationGuard() {
		target(Role.ADMIN, true);
		activeAdmins(2);

		assertThatThrownBy(() -> service.deactivate(TARGET_ID, TARGET_ID))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("own account");
		assertThatThrownBy(() -> service.update(TARGET_ID, update("Target", "target", Role.ADMIN, false), TARGET_ID))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("own account");
	}

	@Test
	void doesNotApplyTheLastAdminRuleToAnInactiveAdmin() {
		Employee admin = target(Role.ADMIN, false);
		activeAdmins(1);

		service.update(TARGET_ID, update("Target", "target", Role.VET, null), OTHER_ADMIN_ID);

		assertThat(admin.getRole()).isEqualTo(Role.VET);
	}

	@Test
	void doesNotApplyTheLastAdminRuleToAVet() {
		Employee vet = target(Role.VET, true);
		activeAdmins(1);

		service.deactivate(TARGET_ID, OTHER_ADMIN_ID);

		assertThat(vet.isActive()).isFalse();
	}
}
