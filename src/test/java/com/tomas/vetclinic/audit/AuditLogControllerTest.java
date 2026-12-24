package com.tomas.vetclinic.audit;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class AuditLogControllerTest {

	private static final String BASE = "/api/audit-logs";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private AuditService auditService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private static String uniqueType() {
		return "TEST-" + UUID.randomUUID();
	}

	private void record(Employee actor, String type, long entityId, AuditAction action, String oldValue,
			String newValue) {
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> testUsers.runAs(actor,
				() -> auditService.record(type, entityId, action, oldValue, newValue)));
	}

	private ResultActions query(String bearer, String queryString) throws Exception {
		return mockMvc.perform(get(BASE + queryString).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	@Test
	void adminSeesOnlyRowsMatchingEntityTypeAndEntityId() throws Exception {
		Employee actor = testUsers.createVet();
		String type = uniqueType();
		record(actor, type, 1L, AuditAction.STATUS_CHANGE, "BOOKED", "CHECKED_IN");
		record(actor, type, 2L, AuditAction.STATUS_CHANGE, "BOOKED", "CANCELLED");
		record(actor, uniqueType(), 1L, AuditAction.STATUS_CHANGE, "BOOKED", "CHECKED_IN");

		query(testUsers.adminBearer(), "?entityType=" + type + "&entityId=1")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.content[0].id").isNumber())
				.andExpect(jsonPath("$.content[0].entityType").value(type))
				.andExpect(jsonPath("$.content[0].entityId").value(1))
				.andExpect(jsonPath("$.content[0].action").value("STATUS_CHANGE"))
				.andExpect(jsonPath("$.content[0].oldValue").value("BOOKED"))
				.andExpect(jsonPath("$.content[0].newValue").value("CHECKED_IN"))
				.andExpect(jsonPath("$.content[0].employeeId").value(actor.getId()))
				.andExpect(jsonPath("$.content[0].employeeUsername").value(actor.getUsername()))
				.andExpect(jsonPath("$.content[0].timestamp").isString())
				.andExpect(jsonPath("$.page.size").value(20))
				.andExpect(jsonPath("$.page.totalElements").value(1));
	}

	@Test
	void resultsAreNewestFirst() throws Exception {
		Employee actor = testUsers.createAdmin();
		String type = uniqueType();
		record(actor, type, 5L, AuditAction.STATUS_CHANGE, "BOOKED", "CHECKED_IN");
		record(actor, type, 5L, AuditAction.STATUS_CHANGE, "CHECKED_IN", "IN_PROGRESS");
		record(actor, type, 5L, AuditAction.STATUS_ROLLBACK, "IN_PROGRESS", "CHECKED_IN");

		query(testUsers.adminBearer(), "?entityType=" + type + "&entityId=5")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(3)))
				.andExpect(jsonPath("$.content[0].action").value("STATUS_ROLLBACK"))
				.andExpect(jsonPath("$.content[1].newValue").value("IN_PROGRESS"))
				.andExpect(jsonPath("$.content[2].newValue").value("CHECKED_IN"));
	}

	@Test
	void filtersByActionAndEmployee() throws Exception {
		Employee first = testUsers.createVet();
		Employee second = testUsers.createAdmin();
		String type = uniqueType();
		record(first, type, 9L, AuditAction.LINE_ITEM_ADDED, "0.00", "10.00");
		record(second, type, 9L, AuditAction.PAYMENT_REGISTERED, "10.00", "0.00");
		String admin = testUsers.adminBearer();

		query(admin, "?entityType=" + type + "&action=PAYMENT_REGISTERED")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.content[0].employeeId").value(second.getId()));
		query(admin, "?entityType=" + type + "&employeeId=" + first.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.content[0].action").value("LINE_ITEM_ADDED"));
	}

	@Test
	void filtersByTimeRange() throws Exception {
		Employee actor = testUsers.createAdmin();
		String type = uniqueType();
		Instant before = Instant.now().minusSeconds(5);
		record(actor, type, 3L, AuditAction.STATUS_CHANGE, "BOOKED", "CHECKED_IN");
		Instant after = Instant.now().plusSeconds(5);
		String admin = testUsers.adminBearer();

		query(admin, "?entityType=" + type + "&from=" + before + "&to=" + after)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)));
		query(admin, "?entityType=" + type + "&from=" + after)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(0)));
		query(admin, "?entityType=" + type + "&to=" + before)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void paginatesResults() throws Exception {
		Employee actor = testUsers.createAdmin();
		String type = uniqueType();
		for (int i = 0; i < 3; i++) {
			record(actor, type, 11L, AuditAction.LINE_ITEM_ADDED, "" + i, "" + (i + 1));
		}

		query(testUsers.adminBearer(), "?entityType=" + type + "&size=2&page=1")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.page.totalElements").value(3))
				.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void returns400WhenFromIsAfterTo() throws Exception {
		Instant now = Instant.now();

		query(testUsers.adminBearer(), "?from=" + now + "&to=" + now.minus(Duration.ofHours(1)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
	}

	@Test
	void returns400ForInvalidDateOrAction() throws Exception {
		String admin = testUsers.adminBearer();

		query(admin, "?from=yesterday").andExpect(status().isBadRequest());
		query(admin, "?action=NOT_AN_ACTION").andExpect(status().isBadRequest());
		query(admin, "?entityId=abc").andExpect(status().isBadRequest());
	}

	@Test
	void returns403ForVet() throws Exception {
		query(testUsers.vetBearer(), "?entityType=APPOINTMENT&entityId=1")
				.andExpect(status().isForbidden());
	}

	@Test
	void returns401WithoutToken() throws Exception {
		mockMvc.perform(get(BASE + "?entityType=APPOINTMENT&entityId=1"))
				.andExpect(status().isUnauthorized());
	}
}
