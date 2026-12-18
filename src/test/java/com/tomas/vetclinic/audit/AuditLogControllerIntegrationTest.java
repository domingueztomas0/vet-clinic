package com.tomas.vetclinic.audit;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class AuditLogControllerIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private AuditService auditService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void adminSeesOnlyRowsMatchingEntityTypeAndEntityId() throws Exception {
		Employee actor = testUsers.createAdmin();
		String type = uniqueType();
		record(actor, type, 1L, AuditAction.STATUS_CHANGE);
		record(actor, type, 1L, AuditAction.LINE_ITEM_ADDED);
		record(actor, type, 2L, AuditAction.STATUS_CHANGE);
		record(actor, uniqueType(), 1L, AuditAction.STATUS_CHANGE);

		mockMvc.perform(get("/api/audit-logs")
						.param("entityType", type).param("entityId", "1")
						.header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(2)))
				.andExpect(jsonPath("$.content[*].entityType", everyItem(is(type))))
				.andExpect(jsonPath("$.content[*].entityId", everyItem(is(1))))
				.andExpect(jsonPath("$.content[0].employeeId").value(actor.getId()))
				.andExpect(jsonPath("$.content[0].employeeUsername").value(actor.getUsername()))
				.andExpect(jsonPath("$.content[0].timestamp").isNotEmpty());
	}

	@Test
	void listsNewestFirstAndFiltersByActionAndEmployee() throws Exception {
		Employee first = testUsers.createAdmin();
		Employee second = testUsers.createVet();
		String type = uniqueType();
		record(first, type, 5L, AuditAction.STATUS_CHANGE);
		record(second, type, 5L, AuditAction.PAYMENT_REGISTERED);
		String admin = testUsers.adminBearer();

		mockMvc.perform(get("/api/audit-logs").param("entityType", type)
						.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(2)))
				.andExpect(jsonPath("$.content[0].action").value("PAYMENT_REGISTERED"))
				.andExpect(jsonPath("$.content[1].action").value("STATUS_CHANGE"));

		mockMvc.perform(get("/api/audit-logs").param("entityType", type).param("action", "STATUS_CHANGE")
						.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.content[0].employeeId").value(first.getId()));

		mockMvc.perform(get("/api/audit-logs").param("entityType", type)
						.param("employeeId", String.valueOf(second.getId()))
						.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.content[0].action").value("PAYMENT_REGISTERED"));
	}

	@Test
	void filtersByTimestampRange() throws Exception {
		Employee actor = testUsers.createAdmin();
		String type = uniqueType();
		record(actor, type, 9L, AuditAction.STATUS_CHANGE);
		String admin = testUsers.adminBearer();

		mockMvc.perform(get("/api/audit-logs").param("entityType", type)
						.param("from", Instant.now().minusSeconds(3600).toString())
						.param("to", Instant.now().plusSeconds(3600).toString())
						.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content", hasSize(1)));

		mockMvc.perform(get("/api/audit-logs").param("entityType", type)
						.param("from", Instant.now().plusSeconds(3600).toString())
						.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content", hasSize(0)));

		mockMvc.perform(get("/api/audit-logs").param("entityType", type)
						.param("to", Instant.now().minusSeconds(3600).toString())
						.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void returns403ForVet() throws Exception {
		mockMvc.perform(get("/api/audit-logs").header(HttpHeaders.AUTHORIZATION, testUsers.vetBearer()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));
	}

	@Test
	void returns401WithoutToken() throws Exception {
		mockMvc.perform(get("/api/audit-logs"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401));
	}

	@Test
	void returns400ForInvalidFilterValues() throws Exception {
		String admin = testUsers.adminBearer();

		mockMvc.perform(get("/api/audit-logs").param("action", "NOPE").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/audit-logs").param("entityId", "abc").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isBadRequest());
	}

	private void record(Employee actor, String type, Long entityId, AuditAction action) {
		Jwt jwt = Jwt.withTokenValue("test-token")
				.header("alg", "HS256")
				.subject(actor.getUsername())
				.claim("employeeId", actor.getId())
				.claim("role", actor.getRole().name())
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(600))
				.build();
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
		new TransactionTemplate(transactionManager).executeWithoutResult(status ->
				auditService.record(type, entityId, action, "old", "new"));
		SecurityContextHolder.clearContext();
	}

	private String uniqueType() {
		return "TEST_" + UUID.randomUUID().toString().substring(0, 8);
	}
}
