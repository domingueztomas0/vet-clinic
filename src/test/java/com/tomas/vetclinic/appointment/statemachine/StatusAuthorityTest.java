package com.tomas.vetclinic.appointment.statemachine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Keeps the state machine the single authority on statuses: no production class outside the
 * {@code appointment.statemachine} package may name an {@code AppointmentStatus} constant, so no status rule can hide
 * in a service, query or controller. Later increments must ask the state machine instead. Plain JUnit, no Spring.
 */
class StatusAuthorityTest {

	private static final Path MAIN_SOURCES = Path.of("src", "main", "java");

	private static final String STATE_MACHINE_DIR = "com/tomas/vetclinic/appointment/statemachine/";

	/**
	 * The only exception: a new appointment starts as BOOKED, which the entity does with a field initializer. Keys are
	 * paths relative to {@code src/main/java}, values the constants the file may name.
	 */
	private static final Map<String, Set<String>> ALLOW_LIST = Map
			.of("com/tomas/vetclinic/appointment/Appointment.java", Set.of("BOOKED"));

	private static final Pattern CONSTANT_REFERENCE = Pattern
			.compile("\\bAppointmentStatus\\s*\\.\\s*([A-Z][A-Z0-9_]*)\\b");

	private static final Pattern STATIC_WILDCARD_IMPORT = Pattern
			.compile("import\\s+static\\s+[\\w.]*\\bAppointmentStatus\\s*\\.\\s*\\*\\s*;");

	@Test
	void noClassOutsideTheStateMachineReferencesAStatusConstantExceptTheInitialBooked() throws IOException {
		List<String> violations = new ArrayList<>();
		int scanned = 0;
		for (Map.Entry<String, String> source : readMainSources().entrySet()) {
			if (source.getKey().startsWith(STATE_MACHINE_DIR)) {
				continue;
			}
			scanned++;
			Set<String> allowed = ALLOW_LIST.getOrDefault(source.getKey(), Set.of());
			for (String constant : referencedConstants(source.getValue())) {
				if (!allowed.contains(constant)) {
					violations.add(source.getKey() + " references AppointmentStatus." + constant);
				}
			}
		}

		assertThat(scanned).as("scanned production files").isGreaterThan(20);
		assertThat(violations).as("status constants outside the state machine").isEmpty();
	}

	@Test
	void theAllowListIsNotStale() throws IOException {
		Map<String, String> sources = readMainSources();

		ALLOW_LIST.forEach((file, constants) -> {
			assertThat(sources).as(file).containsKey(file);
			assertThat(referencedConstants(sources.get(file))).as(file).containsExactlyInAnyOrderElementsOf(constants);
		});
	}

	@Test
	void theStateMachineSourcesAreScannedAsTheOnlyPlaceThatNamesStatuses() throws IOException {
		Map<String, String> sources = readMainSources();

		Set<String> files = new TreeSet<>();
		sources.forEach((file, code) -> {
			if (file.startsWith(STATE_MACHINE_DIR) && !referencedConstants(code).isEmpty()) {
				files.add(file);
			}
		});

		assertThat(files).contains(STATE_MACHINE_DIR + "AppointmentStateMachine.java");
	}

	@Test
	void theTemporaryNotesEditableConstantNoLongerExists() throws IOException {
		readMainSources().forEach((file, code) -> assertThat(code).as(file).doesNotContain("NOTES_EDITABLE"));
	}

	@Test
	void theStateMachineHasNoRepositoryWebSecurityOrClockDependency() throws IOException {
		List<String> forbidden = List.of("Repository", "org.springframework.web", "jakarta.servlet",
				"org.springframework.security", "CurrentUser", "java.time.Clock", "jakarta.persistence");
		readMainSources().forEach((file, code) -> {
			if (file.startsWith(STATE_MACHINE_DIR)) {
				for (String line : code.split("\\R")) {
					if (line.trim().startsWith("import ")) {
						assertThat(forbidden).as(file + ": " + line).noneMatch(line::contains);
					}
				}
			}
		});
	}

	@Test
	void theScannerIgnoresCommentsAndStringsButCatchesCodeReferences() {
		String source = """
				package x;
				import static com.tomas.vetclinic.appointment.AppointmentStatus.*;
				/** Mentions AppointmentStatus.READY in Javadoc. */
				class X {
					// AppointmentStatus.PAID in a line comment
					/* AppointmentStatus.CLOSED
					   in a block comment */
					String s = "AppointmentStatus.CANCELLED";
					char c = '"';
					String t = \"\"\"
						AppointmentStatus.ON_HOLD
						\"\"\";
					Object o = AppointmentStatus.BOOKED;
					Object p = com.tomas.vetclinic.appointment.AppointmentStatus.IN_PROGRESS;
					Object q = AppointmentStatus.valueOf("READY");
				}
				""";

		assertThat(referencedConstants(stripCommentsAndLiterals(source)))
				.containsExactlyInAnyOrder("BOOKED", "IN_PROGRESS", "*");
	}

	private static Map<String, String> readMainSources() throws IOException {
		assertThat(MAIN_SOURCES).as("run from the project root").isDirectory();
		Map<String, String> sources = new TreeMap<>();
		try (Stream<Path> files = Files.walk(MAIN_SOURCES)) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				String relative = MAIN_SOURCES.relativize(file).toString().replace('\\', '/');
				sources.put(relative, stripCommentsAndLiterals(Files.readString(file)));
			}
		}
		return sources;
	}

	/** The constants named as {@code AppointmentStatus.X} in code, plus {@code *} for a static wildcard import. */
	private static Set<String> referencedConstants(String code) {
		Set<String> constants = new TreeSet<>();
		Matcher matcher = CONSTANT_REFERENCE.matcher(code);
		while (matcher.find()) {
			constants.add(matcher.group(1));
		}
		if (STATIC_WILDCARD_IMPORT.matcher(code).find()) {
			constants.add("*");
		}
		return constants;
	}

	/** Blanks out comments, string literals, text blocks and char literals, keeping line breaks. */
	static String stripCommentsAndLiterals(String source) {
		StringBuilder out = new StringBuilder(source.length());
		int i = 0;
		int n = source.length();
		while (i < n) {
			char c = source.charAt(i);
			if (source.startsWith("//", i)) {
				while (i < n && source.charAt(i) != '\n') {
					i++;
				}
			}
			else if (source.startsWith("/*", i)) {
				int end = source.indexOf("*/", i + 2);
				int stop = end < 0 ? n : end + 2;
				keepLineBreaks(source, i, stop, out);
				i = stop;
			}
			else if (source.startsWith("\"\"\"", i)) {
				int stop = i + 3;
				while (stop < n && !source.startsWith("\"\"\"", stop)) {
					stop += source.charAt(stop) == '\\' ? 2 : 1;
				}
				stop = Math.min(n, stop + 3);
				keepLineBreaks(source, i, stop, out);
				i = stop;
			}
			else if (c == '"' || c == '\'') {
				int stop = i + 1;
				while (stop < n && source.charAt(stop) != c && source.charAt(stop) != '\n') {
					stop += source.charAt(stop) == '\\' ? 2 : 1;
				}
				i = Math.min(n, stop + 1);
				out.append(c).append(c);
			}
			else {
				out.append(c);
				i++;
			}
		}
		return out.toString();
	}

	private static void keepLineBreaks(String source, int from, int to, StringBuilder out) {
		for (int k = from; k < to && k < source.length(); k++) {
			if (source.charAt(k) == '\n') {
				out.append('\n');
			}
		}
		out.append(' ');
	}
}
