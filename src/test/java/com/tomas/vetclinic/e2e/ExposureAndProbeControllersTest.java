package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.jayway.jsonpath.JsonPath;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Exposure checks: the H2 console and the other actuator endpoints are not reachable, an unexpected error leaks nothing,
 * and the two test-only probe controllers (kept on purpose, they live in {@code src/test}) are not part of the main
 * code.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ExposureAndProbeControllersTest {

	private static final Path MAIN_SOURCES = Path.of("src", "main", "java");

	/** A string literal that starts a path with the test-only prefix, for example {@code "/test-errors"}. */
	private static final Pattern TEST_PATH_LITERAL = Pattern.compile("\"/?test-[^\"]*\"");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private Environment environment;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping handlerMapping;

	@Test
	void theH2ConsoleIsDisabledByConfiguration() {
		assertThat(environment.getProperty("spring.h2.console.enabled")).isEqualTo("false");
	}

	@Test
	void unauthenticatedRequestsToTheH2ConsoleAndAnActuatorEndpointAreRejected() throws Exception {
		for (String path : List.of("/h2-console", "/h2-console/", "/actuator/env", "/actuator/beans")) {
			mockMvc.perform(get(path)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.status").value(401));
		}
	}

	@Test
	void anAdminFindsNeitherTheH2ConsoleNorAnActuatorEndpointOtherThanHealth() throws Exception {
		String admin = testUsers.adminBearer();

		for (String path : List.of("/h2-console", "/h2-console/", "/actuator/env", "/actuator/beans")) {
			mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.status").value(404));
		}
	}

	@Test
	void anUnexpectedErrorBodyHasNoStackTraceClassNameOrExceptionText() throws Exception {
		String body = mockMvc.perform(get("/test-errors/unexpected").header(HttpHeaders.AUTHORIZATION,
				testUsers.adminBearer())).andExpect(status().isInternalServerError()).andReturn().getResponse()
				.getContentAsString();

		Map<String, Object> json = JsonPath.read(body, "$");
		assertThat(json.keySet()).containsExactlyInAnyOrder("timestamp", "status", "error", "message", "path",
				"details");
		assertThat(json.get("message")).isEqualTo("Unexpected internal error");
		assertThat(body).doesNotContain("Exception").doesNotContain("IllegalStateException").doesNotContain("java.")
				.doesNotContain("com.tomas").doesNotContain("at com.").doesNotContain("trace")
				.doesNotContain("boom");
	}

	@Test
	void noClassUnderSrcMainMapsAPathStartingWithTest() throws IOException {
		List<String> offenders = new ArrayList<>();
		try (Stream<Path> files = Files.walk(MAIN_SOURCES)) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				if (TEST_PATH_LITERAL.matcher(Files.readString(file)).find()) {
					offenders.add(MAIN_SOURCES.relativize(file).toString());
				}
			}
		}

		assertThat(offenders).as("main sources that mention a /test- path").isEmpty();
	}

	@Test
	void everyMappedTestPathBelongsToAClassFromTheTestClasspath() {
		Set<String> probePaths = new TreeSet<>();
		List<String> mainClassesMappingATestPath = new ArrayList<>();
		for (var entry : handlerMapping.getHandlerMethods().entrySet()) {
			RequestMappingInfo info = entry.getKey();
			HandlerMethod handler = entry.getValue();
			boolean inTestClasses = locationOf(handler.getBeanType()).contains("test-classes");
			for (String path : info.getPathPatternsCondition().getPatternValues()) {
				if (path.startsWith("/test-")) {
					probePaths.add(path);
					if (!inTestClasses) {
						mainClassesMappingATestPath.add(handler.getBeanType().getName() + " -> " + path);
					}
				}
			}
		}

		assertThat(mainClassesMappingATestPath).isEmpty();
		assertThat(probePaths).as("the two probe controllers are registered from src/test")
				.contains("/test-errors/unexpected", "/test-security/admin-only");
	}

	private static String locationOf(Class<?> type) {
		return type.getProtectionDomain().getCodeSource().getLocation().toString().replace('\\', '/');
	}
}
