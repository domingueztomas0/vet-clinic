package com.tomas.vetclinic.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class AuditServiceIntegrationTest {

	@Autowired
	private AuditService auditService;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void persistsOneRowWithActingEmployeeAndTimestampInsideTransaction() {
		Employee vet = testUsers.createVet();
		actAs(vet);
		String entityType = uniqueType();

		new TransactionTemplate(transactionManager).executeWithoutResult(status ->
				auditService.record(entityType, 7L, AuditAction.STATUS_CHANGE, "BOOKED", "CHECKED_IN"));

		Page<AuditLogResponse> rows = find(entityType);
		assertThat(rows.getTotalElements()).isEqualTo(1);
		AuditLogResponse row = rows.getContent().get(0);
		assertThat(row.employeeId()).isEqualTo(vet.getId());
		assertThat(row.employeeUsername()).isEqualTo(vet.getUsername());
		assertThat(row.timestamp()).isNotNull();
		assertThat(row.entityId()).isEqualTo(7L);
		assertThat(row.action()).isEqualTo(AuditAction.STATUS_CHANGE);
		assertThat(row.oldValue()).isEqualTo("BOOKED");
		assertThat(row.newValue()).isEqualTo("CHECKED_IN");
	}

	@Test
	void leavesNoAuditRowWhenSurroundingTransactionRollsBack() {
		actAs(testUsers.createAdmin());
		String entityType = uniqueType();

		assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			auditService.record(entityType, 1L, AuditAction.PAYMENT_REGISTERED, "30.00", "0.00");
			throw new IllegalStateException("business failure");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(find(entityType).getTotalElements()).isZero();
	}

	@Test
	void rejectsRecordingOutsideATransaction() {
		actAs(testUsers.createAdmin());

		assertThatThrownBy(() -> auditService.record(uniqueType(), 1L, AuditAction.STATUS_CHANGE, "a", "b"))
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	private Page<AuditLogResponse> find(String entityType) {
		return auditService.search(entityType, null, null, null, null, null, PageRequest.of(0, 20));
	}

	private void actAs(Employee employee) {
		Jwt jwt = Jwt.withTokenValue("test-token")
				.header("alg", "HS256")
				.subject(employee.getUsername())
				.claim("employeeId", employee.getId())
				.claim("role", employee.getRole().name())
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(600))
				.build();
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
	}

	private String uniqueType() {
		return "TEST_" + UUID.randomUUID().toString().substring(0, 8);
	}
}
