package com.tomas.vetclinic.common;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
class ErrorHandlingIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	private String adminBearer;

	@BeforeEach
	void createAdminToken() {
		adminBearer = testUsers.adminBearer();
	}

	@Test
	void returns400WithFieldDetailsForInvalidBody() throws Exception {
		ResultActions result = mockMvc.perform(authenticated(post("/test-errors/validation"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"  \"}"));

		assertErrorShape(result, 400, "Bad Request", "/test-errors/validation")
				.andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.details", hasSize(1)))
				.andExpect(jsonPath("$.details[0].field").value("name"))
				.andExpect(jsonPath("$.details[0].message").value("must not be blank"));
	}

	@Test
	void returns400ForMalformedJsonBody() throws Exception {
		ResultActions result = mockMvc.perform(authenticated(post("/test-errors/validation"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\": "));

		assertErrorShape(result, 400, "Bad Request", "/test-errors/validation")
				.andExpect(jsonPath("$.message").value("Malformed JSON request body"))
				.andExpect(jsonPath("$.details", hasSize(0)));
	}

	@Test
	void returns400ForConstraintViolation() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/constraint-violation"))), 400,
				"Bad Request", "/test-errors/constraint-violation")
				.andExpect(jsonPath("$.message").value("Validation failed"));
	}

	@Test
	void returns400WithFieldDetailsForInvalidRequestParameter() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/param-validation")).param("size", "0")),
				400, "Bad Request", "/test-errors/param-validation")
				.andExpect(jsonPath("$.details", hasSize(1)))
				.andExpect(jsonPath("$.details[0].field").value("size"))
				.andExpect(jsonPath("$.details[0].message").value("must be at least 1"));
	}

	@Test
	void returns400ForPathVariableTypeMismatch() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/type-mismatch/abc"))), 400, "Bad Request",
				"/test-errors/type-mismatch/abc")
				.andExpect(jsonPath("$.details", hasSize(1)))
				.andExpect(jsonPath("$.details[0].field").value("id"));
	}

	@Test
	void returns404ForNotFoundException() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/not-found"))), 404, "Not Found",
				"/test-errors/not-found")
				.andExpect(jsonPath("$.message").value("Thing 7 not found"))
				.andExpect(jsonPath("$.details", hasSize(0)));
	}

	@Test
	void returns404ForUnknownPath() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/does-not-exist"))), 404, "Not Found",
				"/test-errors/does-not-exist");
	}

	@Test
	void returns409ForConflictException() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/conflict"))), 409, "Conflict",
				"/test-errors/conflict")
				.andExpect(jsonPath("$.message").value("Thing already exists"));
	}

	@Test
	void returns409ForBusinessRuleException() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/business-rule"))), 409, "Conflict",
				"/test-errors/business-rule")
				.andExpect(jsonPath("$.message").value("Rule violated"));
	}

	@Test
	void returns409ForDataIntegrityViolationWithoutLeakingSqlDetails() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/data-integrity"))), 409, "Conflict",
				"/test-errors/data-integrity")
				.andExpect(content().string(not(containsString("UK_SECRET_NAME"))));
	}

	@Test
	void returns409ForOptimisticLockConflictWithoutLeakingEntityDetails() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/optimistic-lock"))), 409, "Conflict",
				"/test-errors/optimistic-lock")
				.andExpect(content().string(not(containsString("SecretEntity"))));
	}

	@Test
	void returns500WithoutStackTraceForUnexpectedException() throws Exception {
		assertErrorShape(mockMvc.perform(authenticated(get("/test-errors/unexpected"))), 500,
				"Internal Server Error", "/test-errors/unexpected")
				.andExpect(jsonPath("$.message").value("Unexpected error"))
				.andExpect(content().string(not(containsString("internal secret detail"))))
				.andExpect(content().string(not(containsString("IllegalStateException"))))
				.andExpect(content().string(not(containsString("at com.tomas"))));
	}

	@Test
	void healthEndpointReturnsUp() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	private MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder request) {
		return request.header(HttpHeaders.AUTHORIZATION, adminBearer);
	}

	private ResultActions assertErrorShape(ResultActions result, int status, String error, String path)
			throws Exception {
		return result
				.andExpect(status().is(status))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.timestamp", notNullValue()))
				.andExpect(jsonPath("$.status").value(status))
				.andExpect(jsonPath("$.error").value(error))
				.andExpect(jsonPath("$.message", notNullValue()))
				.andExpect(jsonPath("$.path").value(path))
				.andExpect(jsonPath("$.details", notNullValue()));
	}
}
