package com.tomas.vetclinic.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Small HTTP client over MockMvc for end-to-end tests. Tokens are obtained through {@code /api/auth/login} and every
 * response body is kept so a test can check at the end that nothing sensitive was ever returned.
 */
public class ApiClient {

	private final MockMvc mockMvc;
	private final ObjectMapper objectMapper;
	private final List<String> responseBodies = new ArrayList<>();

	public ApiClient(MockMvc mockMvc, ObjectMapper objectMapper) {
		this.mockMvc = mockMvc;
		this.objectMapper = objectMapper;
	}

	/** Logs in through the real endpoint and returns the value of the {@code Authorization} header. */
	public String login(String username, String password) throws Exception {
		JsonNode response = expect(200, HttpMethod.POST, "/api/auth/login", null,
				Map.of("username", username, "password", password));
		assertThat(response.get("tokenType").asString()).isEqualTo("Bearer");
		return "Bearer " + response.get("token").asString();
	}

	/** Performs a request and returns the status and the parsed body ({@code null} when the body is empty). */
	public Response call(HttpMethod method, String path, String bearer, Object body) throws Exception {
		MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, path);
		if (bearer != null) {
			request.header(HttpHeaders.AUTHORIZATION, bearer);
		}
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON)
					.content(body instanceof String raw ? raw : objectMapper.writeValueAsString(body));
		}
		MvcResult result = mockMvc.perform(request).andReturn();
		String content = result.getResponse().getContentAsString();
		responseBodies.add(content);
		JsonNode json = content.isBlank() || !isJson(result.getResponse().getContentType()) ? null
				: objectMapper.readTree(content);
		return new Response(result.getResponse().getStatus(), content, json);
	}

	/** Performs a request, asserts the expected status and returns the parsed body. */
	public JsonNode expect(int status, HttpMethod method, String path, String bearer, Object body) throws Exception {
		Response response = call(method, path, bearer, body);
		assertThat(response.status()).as("%s %s -> %s", method, path, response.content()).isEqualTo(status);
		return response.json();
	}

	public JsonNode get(int status, String path, String bearer) throws Exception {
		return expect(status, HttpMethod.GET, path, bearer, null);
	}

	public JsonNode post(int status, String path, String bearer, Object body) throws Exception {
		return expect(status, HttpMethod.POST, path, bearer, body);
	}

	/** Every response body returned so far. */
	public List<String> responseBodies() {
		return List.copyOf(responseBodies);
	}

	/** Asserts that no response so far exposed a password hash, a password, or a stack trace. */
	public void assertNothingSensitiveWasReturned() {
		assertThat(responseBodies).isNotEmpty();
		for (String body : responseBodies) {
			assertThat(body).doesNotContainIgnoringCase("passwordHash").doesNotContain("$2a$").doesNotContain("$2b$")
					.doesNotContain("\"password\"").doesNotContain("stackTrace").doesNotContain("\"trace\"")
					.doesNotContain("\tat ").doesNotContain("java.lang.").doesNotContain("org.springframework.");
		}
	}

	private static boolean isJson(String contentType) {
		return contentType != null && MediaType.parseMediaType(contentType).getSubtype().endsWith("json");
	}

	/** The outcome of a request. */
	public record Response(int status, String content, JsonNode json) {
	}
}
