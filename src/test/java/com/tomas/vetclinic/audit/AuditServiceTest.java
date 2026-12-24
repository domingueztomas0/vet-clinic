package com.tomas.vetclinic.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class AuditServiceTest {

	@Autowired
	private AuditService auditService;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private static String uniqueType() {
		return "TEST-" + UUID.randomUUID();
	}

	private List<Map<String, Object>> rows(String entityType, long entityId) {
		return jdbcTemplate.queryForList("select * from audit_logs where entity_type = ? and entity_id = ?",
				entityType, entityId);
	}

	@Test
	void recordPersistsOneRowWithTheActingEmployeeAndATimestamp() {
		Employee vet = testUsers.createVet();
		String type = uniqueType();
		Instant before = Instant.now();

		new TransactionTemplate(transactionManager).executeWithoutResult(status -> testUsers.runAs(vet,
				() -> auditService.record(type, 42L, AuditAction.STATUS_CHANGE, "BOOKED", "CHECKED_IN")));

		List<Map<String, Object>> rows = rows(type, 42L);
		assertThat(rows).hasSize(1);
		Map<String, Object> row = rows.get(0);
		assertThat(row.get("EMPLOYEE_ID")).isEqualTo(vet.getId());
		assertThat(row.get("EMPLOYEE_USERNAME")).isEqualTo(vet.getUsername());
		assertThat(row.get("ACTION")).isEqualTo("STATUS_CHANGE");
		assertThat(row.get("OLD_VALUE")).isEqualTo("BOOKED");
		assertThat(row.get("NEW_VALUE")).isEqualTo("CHECKED_IN");
		assertThat(row.get("TIMESTAMP")).isNotNull();
		AuditLog stored = auditService.search(type, 42L, null, null, null, null, Pageable.unpaged()).getContent()
				.get(0);
		assertThat(stored.getTimestamp()).isBetween(before, Instant.now());
	}

	@Test
	void recordLeavesNoRowWhenTheSurroundingTransactionRollsBack() {
		Employee admin = testUsers.createAdmin();
		String type = uniqueType();

		assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			testUsers.runAs(admin,
					() -> auditService.record(type, 7L, AuditAction.LINE_ITEM_ADDED, "10.00", "20.00"));
			status.setRollbackOnly();
			throw new IllegalStateException("the audited change failed");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(rows(type, 7L)).isEmpty();
	}

	@Test
	void recordRefusesToRunOutsideATransaction() {
		Employee admin = testUsers.createAdmin();
		String type = uniqueType();

		assertThatThrownBy(() -> testUsers.runAs(admin,
				() -> auditService.record(type, 1L, AuditAction.PAYMENT_REGISTERED, null, "0.00")))
				.isInstanceOf(IllegalTransactionStateException.class);

		assertThat(rows(type, 1L)).isEmpty();
	}

	@Test
	void auditTableHasAnIndexOnEntityTypeAndEntityId() {
		Integer count = jdbcTemplate.queryForObject("select count(*) from information_schema.indexes "
				+ "where upper(table_name) = 'AUDIT_LOGS' and upper(index_name) = 'IDX_AUDIT_LOGS_ENTITY'",
				Integer.class);

		assertThat(count).isGreaterThan(0);
	}
}
