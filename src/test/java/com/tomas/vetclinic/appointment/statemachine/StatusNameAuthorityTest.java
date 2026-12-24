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
 * Second half of {@link StatusAuthorityTest}: besides {@code AppointmentStatus.<CONSTANT>}, no production class outside
 * the {@code appointment.statemachine} package may name a status in a {@code case <STATUS>} switch label or inside a
 * string literal (for example {@code valueOf("READY")}, or JPQL such as {@code status not in ('CLOSED','CANCELLED')}).
 * A status rule hidden in a query or a switch would bypass the state machine. Plain JUnit, no Spring.
 */
class StatusNameAuthorityTest {

	private static final Path MAIN_SOURCES = Path.of("src", "main", "java");

	private static final String STATE_MACHINE_DIR = "com/tomas/vetclinic/appointment/statemachine/";

	private static final String STATUS_NAMES = "BOOKED|CHECKED_IN|IN_PROGRESS|ON_HOLD|READY|PAID|CLOSED|CANCELLED";

	/** Files that may name statuses outside the state machine, with the names allowed and why. Nothing legitimate yet. */
	private static final Map<String, Set<String>> ALLOW_LIST = Map.of();

	private static final Pattern CASE_LABEL = Pattern.compile("\\bcase\\s+(" + STATUS_NAMES + ")\\b");

	private static final Pattern STATUS_WORD = Pattern.compile("\\b(" + STATUS_NAMES + ")\\b");

	@Test
	void noClassOutsideTheStateMachineNamesAStatusInACaseLabelOrAStringLiteral() throws IOException {
		List<String> violations = new ArrayList<>();
		int scanned = 0;
		for (Map.Entry<String, String> source : readMainSources().entrySet()) {
			if (source.getKey().startsWith(STATE_MACHINE_DIR)) {
				continue;
			}
			scanned++;
			Set<String> allowed = ALLOW_LIST.getOrDefault(source.getKey(), Set.of());
			for (String finding : findings(source.getValue())) {
				String name = finding.substring(finding.lastIndexOf(' ') + 1);
				if (!allowed.contains(name)) {
					violations.add(source.getKey() + ": " + finding);
				}
			}
		}

		assertThat(scanned).as("scanned production files").isGreaterThan(20);
		assertThat(violations).as("status names outside the state machine").isEmpty();
	}

	@Test
	void theAllowListIsNotStale() throws IOException {
		Map<String, String> sources = readMainSources();

		ALLOW_LIST.forEach((file, names) -> {
			assertThat(sources).as(file).containsKey(file);
			Set<String> found = new TreeSet<>();
			findings(sources.get(file)).forEach(finding -> found.add(finding.substring(finding.lastIndexOf(' ') + 1)));
			assertThat(found).as(file).containsExactlyInAnyOrderElementsOf(names);
		});
	}

	@Test
	void theScannerCatchesCaseLabelsAndStatusNamesInStringLiteralsAndTextBlocks() {
		String source = """
				class X {
					int f(Object s) {
						switch (s) {
							case READY:
								return 1;
							case  IN_PROGRESS -> { return 2; }
							default:
								return 0;
						}
					}
					String a = "select a from Appointment a where a.status in ('CLOSED')";
					Object b = AppointmentStatus.valueOf("READY");
					String c = "status not in ('CLOSED','CANCELLED')";
					String d = \"\"\"
						select a from Appointment a
						where a.status = 'ON_HOLD'
						\"\"\";
					char q = '"';
					String e = "BOOKED";
					String f = "escaped \\" PAID \\" quote";
					String g = "CHECKED_IN";
				}
				""";

		assertThat(findings(source)).containsExactlyInAnyOrder("case READY", "case IN_PROGRESS", "literal CLOSED",
				"literal READY", "literal CLOSED", "literal CANCELLED", "literal ON_HOLD", "literal BOOKED",
				"literal PAID", "literal CHECKED_IN");
	}

	@Test
	void theScannerIgnoresCommentsAndWordsThatMerelyContainAStatusName() {
		String source = """
				/** Javadoc: the appointment is READY and case PAID is mentioned, "CLOSED" too. */
				class X {
					// case BOOKED: and "CANCELLED" in a line comment
					/* case READY:
					   "IN_PROGRESS" in a block comment */
					String url = "http://example.com/ready";
					String a = "ALREADY";
					String b = "NOT_READY_YET";
					String c = "UNPAID";
					String d = "Ready";
					Object e = x.ready();
					int caseReady = 1;
				}
				""";

		assertThat(findings(source)).isEmpty();
	}

	/** The status names the source names in a {@code case} label or in a string literal, comments excluded. */
	private static List<String> findings(String source) {
		List<String> findings = new ArrayList<>();
		Matcher caseLabels = CASE_LABEL.matcher(StatusAuthorityTest.stripCommentsAndLiterals(source));
		while (caseLabels.find()) {
			findings.add("case " + caseLabels.group(1));
		}
		for (String literal : stringLiterals(source)) {
			Matcher words = STATUS_WORD.matcher(literal);
			while (words.find()) {
				findings.add("literal " + words.group(1));
			}
		}
		return findings;
	}

	/** The contents of every string literal and text block, skipping comments and char literals. */
	static List<String> stringLiterals(String source) {
		List<String> literals = new ArrayList<>();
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
				i = end < 0 ? n : end + 2;
			}
			else if (source.startsWith("\"\"\"", i)) {
				int stop = i + 3;
				while (stop < n && !source.startsWith("\"\"\"", stop)) {
					stop += source.charAt(stop) == '\\' ? 2 : 1;
				}
				literals.add(source.substring(Math.min(n, i + 3), Math.min(n, stop)));
				i = Math.min(n, stop + 3);
			}
			else if (c == '"') {
				int stop = i + 1;
				while (stop < n && source.charAt(stop) != '"' && source.charAt(stop) != '\n') {
					stop += source.charAt(stop) == '\\' ? 2 : 1;
				}
				literals.add(source.substring(i + 1, Math.min(n, stop)));
				i = Math.min(n, stop + 1);
			}
			else if (c == '\'') {
				int stop = i + 1;
				while (stop < n && source.charAt(stop) != '\'' && source.charAt(stop) != '\n') {
					stop += source.charAt(stop) == '\\' ? 2 : 1;
				}
				i = Math.min(n, stop + 1);
			}
			else {
				i++;
			}
		}
		return literals;
	}

	private static Map<String, String> readMainSources() throws IOException {
		assertThat(MAIN_SOURCES).as("run from the project root").isDirectory();
		Map<String, String> sources = new TreeMap<>();
		try (Stream<Path> files = Files.walk(MAIN_SOURCES)) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				String relative = MAIN_SOURCES.relativize(file).toString().replace('\\', '/');
				sources.put(relative, Files.readString(file));
			}
		}
		return sources;
	}
}
