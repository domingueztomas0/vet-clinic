package com.tomas.vetclinic.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class GlobalExceptionHandlerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	private String bearer;

	@BeforeEach
	void createAuthenticatedUser() {
		bearer = testUsers.adminBearer();
	}

	@Test
	void returns400WithDetailsWhenBodyIsInvalid() throws Exception {
		ResultActions result = mockMvc.perform(post("/test-errors/validation")
				.header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"\"}"));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/test-errors/validation");
		result.andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.details.length()").value(1))
				.andExpect(jsonPath("$.details[0].field").value("name"))
				.andExpect(jsonPath("$.details[0].message").value("name must not be blank"));
	}

	@Test
	void returns400WithDetailsWhenRequestParameterViolatesConstraint() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/param-validation")
				.header(HttpHeaders.AUTHORIZATION, bearer)
				.param("page", "0"));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/test-errors/param-validation");
		result.andExpect(jsonPath("$.details[0].field").value("page"))
				.andExpect(jsonPath("$.details[0].message").value("must be at least 1"));
	}

	@Test
	void returns400WhenRequiredParameterIsMissing() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/param-validation")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/test-errors/param-validation");
		result.andExpect(jsonPath("$.details[0].field").value("page"));
	}

	@Test
	void returns400WithDetailsWhenConstraintViolationIsThrown() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/constraint-violation")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/test-errors/constraint-violation");
		result.andExpect(jsonPath("$.details[0].field").value("name"))
				.andExpect(jsonPath("$.details[0].message").value("name must not be blank"));
	}

	@Test
	void returns400WhenJsonBodyIsMalformed() throws Exception {
		ResultActions result = mockMvc.perform(post("/test-errors/validation")
				.header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\": "));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/test-errors/validation");
		result.andExpect(jsonPath("$.message").value("Malformed or unreadable request body"))
				.andExpect(jsonPath("$.details").isEmpty());
	}

	@Test
	void returns400WhenPathVariableHasWrongType() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/type-mismatch/abc")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/test-errors/type-mismatch/abc");
		result.andExpect(jsonPath("$.details[0].field").value("id"));
	}

	@Test
	void returns404WhenNotFoundExceptionIsThrown() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/not-found")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isNotFound());
		assertErrorShape(result, 404, "Not Found", "/test-errors/not-found");
		result.andExpect(jsonPath("$.message").value("Pet 42 not found"));
	}

	@Test
	void returns404WhenNoHandlerMatchesTheUrl() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/does-not-exist")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isNotFound());
		assertErrorShape(result, 404, "Not Found", "/test-errors/does-not-exist");
	}

	@Test
	void returns405WhenHttpMethodIsNotSupported() throws Exception {
		ResultActions result = mockMvc.perform(post("/test-errors/not-found")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isMethodNotAllowed());
		assertErrorShape(result, 405, "Method Not Allowed", "/test-errors/not-found");
	}

	@Test
	void returns409WhenConflictExceptionIsThrown() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/conflict")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isConflict());
		assertErrorShape(result, 409, "Conflict", "/test-errors/conflict");
		result.andExpect(jsonPath("$.message").value("Chip number already exists"));
	}

	@Test
	void returns409WhenBusinessRuleExceptionIsThrown() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/business-rule")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isConflict());
		assertErrorShape(result, 409, "Conflict", "/test-errors/business-rule");
		result.andExpect(jsonPath("$.message").value("Balance must be zero"));
	}

	@Test
	void returns409WithoutLeakingDatabaseDetailsOnDataIntegrityViolation() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/data-integrity")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isConflict());
		assertErrorShape(result, 409, "Conflict", "/test-errors/data-integrity");
		result.andExpect(jsonPath("$.message").value("The operation conflicts with existing data"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SECRET_TABLE"))));
	}

	@Test
	void returns409WithTheConcurrencyMessageOnOptimisticLockFailure() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/optimistic-lock")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isConflict());
		assertErrorShape(result, 409, "Conflict", "/test-errors/optimistic-lock");
		result.andExpect(jsonPath("$.message").value("The appointment was modified concurrently, reload and retry"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SECRET_ENTITY"))));
	}

	@Test
	void returns409OnAnyOptimisticLockingFailureSubclass() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/optimistic-locking-failure")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isConflict());
		assertErrorShape(result, 409, "Conflict", "/test-errors/optimistic-locking-failure");
		result.andExpect(jsonPath("$.message").value("The appointment was modified concurrently, reload and retry"));
	}

	@Test
	void returns400NamingThePropertyWhenSpringDataCannotResolveASortProperty() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/unknown-sort-property")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/test-errors/unknown-sort-property");
		result.andExpect(jsonPath("$.message").value("Cannot sort by 'bogus'"));
	}

	@Test
	void returns400WhenTheUnknownSortPropertyIsWrappedInInvalidDataAccessApiUsageException() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/wrapped-unknown-sort-property")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isBadRequest());
		assertErrorShape(result, 400, "Bad Request", "/test-errors/wrapped-unknown-sort-property");
		result.andExpect(jsonPath("$.message").value("Cannot sort by 'bogus'"));
	}

	@Test
	void keepsReturning500ForAnInvalidDataAccessUsageThatIsNotASortProblem() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/invalid-data-access-usage")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isInternalServerError());
		assertErrorShape(result, 500, "Internal Server Error", "/test-errors/invalid-data-access-usage");
		result.andExpect(jsonPath("$.message").value("Unexpected internal error"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("internal details"))));
	}

	@Test
	void returns500WithoutStackTraceOnUnexpectedError() throws Exception {
		ResultActions result = mockMvc.perform(get("/test-errors/unexpected")
				.header(HttpHeaders.AUTHORIZATION, bearer));

		result.andExpect(status().isInternalServerError());
		assertErrorShape(result, 500, "Internal Server Error", "/test-errors/unexpected");
		result.andExpect(jsonPath("$.message").value("Unexpected internal error"))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("boom"))))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("at com."))));
	}

	private void assertErrorShape(ResultActions result, int status, String error, String path) throws Exception {
		result.andExpect(jsonPath("$.timestamp").isString())
				.andExpect(jsonPath("$.status").value(status))
				.andExpect(jsonPath("$.error").value(error))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.path").value(path))
				.andExpect(jsonPath("$.details").isArray());
	}
}
