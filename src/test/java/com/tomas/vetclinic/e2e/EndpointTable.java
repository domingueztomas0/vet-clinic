package com.tomas.vetclinic.e2e;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import com.tomas.vetclinic.employee.Role;

import org.springframework.http.HttpMethod;

/**
 * The single list of business endpoints: one row per HTTP method and path with a syntactically valid sample body and
 * the roles that may call it. The authorization sweep drives its 401 and 403 checks from it, and the completeness test
 * fails when a mapped endpoint has no row, so a future endpoint cannot be forgotten.
 */
final class EndpointTable {

	/** An arbitrary id that no row exists for (the sweep never needs a real record for a 401 or a 403). */
	static final String ARBITRARY_ID = "999999999";

	private static final Set<Role> ADMIN_ONLY = EnumSet.of(Role.ADMIN);

	private static final Set<Role> VET_ONLY = EnumSet.of(Role.VET);

	private static final Set<Role> BOTH = EnumSet.of(Role.ADMIN, Role.VET);

	/**
	 * One endpoint. {@code pathTemplate} is the mapping as declared (with {@code {id}}-style variables), {@code query}
	 * an optional query string, and {@code body} produces a fresh valid body per call (unique phones, codes and
	 * usernames, so a call that is allowed never collides with an earlier one). A {@code publicEndpoint} needs no
	 * token and is excluded from the 401 and 403 checks.
	 */
	record Row(HttpMethod method, String pathTemplate, String query, Supplier<String> body, Set<Role> allowedRoles,
			boolean publicEndpoint) {

		String key() {
			return method.name() + " " + pathTemplate;
		}

		/** The request path with every variable replaced by an arbitrary id. */
		String concretePath() {
			return pathTemplate.replaceAll("\\{[^}]+}", ARBITRARY_ID);
		}

		String url() {
			return concretePath() + (query == null ? "" : "?" + query);
		}

		boolean allows(Role role) {
			return publicEndpoint || allowedRoles.contains(role);
		}

		@Override
		public String toString() {
			return key() + (publicEndpoint ? " (public)" : " " + allowedRoles);
		}
	}

	private EndpointTable() {
	}

	private static Row adminOnly(HttpMethod method, String path, Supplier<String> body) {
		return new Row(method, path, null, body, ADMIN_ONLY, false);
	}

	private static Row vetOnly(HttpMethod method, String path, Supplier<String> body) {
		return new Row(method, path, null, body, VET_ONLY, false);
	}

	private static Row both(HttpMethod method, String path, String query, Supplier<String> body) {
		return new Row(method, path, query, body, BOTH, false);
	}

	private static Supplier<String> none() {
		return () -> null;
	}

	private static Supplier<String> fixed(String body) {
		return () -> body;
	}

	private static String unique() {
		return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
	}

	private static String uniquePhone() {
		return String.valueOf(ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L));
	}

	private static Supplier<String> employeeBody() {
		return () -> {
			String t = unique();
			return "{\"fullName\":\"Sweep Employee " + t + "\",\"username\":\"sweep-" + t
					+ "\",\"password\":\"SweepPassw0rd!\",\"role\":\"VET\",\"specialization\":\"Dentist\"}";
		};
	}

	private static Supplier<String> employeeUpdateBody() {
		return () -> "{\"fullName\":\"Sweep Employee\",\"username\":\"sweep-" + unique()
				+ "\",\"role\":\"VET\",\"specialization\":\"Dentist\",\"active\":true}";
	}

	private static Supplier<String> ownerBody() {
		return () -> "{\"fullName\":\"Sweep Owner " + unique() + "\",\"phone\":\"" + uniquePhone()
				+ "\",\"email\":\"sweep@example.com\"}";
	}

	private static Supplier<String> petBody() {
		return () -> "{\"name\":\"Sweep Pet " + unique() + "\",\"species\":\"DOG\"}";
	}

	private static Supplier<String> serviceBody() {
		return () -> "{\"code\":\"SWEEP-" + unique() + "\",\"name\":\"Sweep service\",\"durationMinutes\":15,"
				+ "\"price\":10.00}";
	}

	private static Supplier<String> medicationBody() {
		return () -> "{\"sku\":\"SWEEP-" + unique() + "\",\"name\":\"Sweep medication\",\"dosageForm\":\"tablet\","
				+ "\"purchasePrice\":1.00,\"salePrice\":2.00}";
	}

	/** Every business endpoint of the application. */
	static List<Row> rows() {
		List<Row> rows = new ArrayList<>();
		rows.add(new Row(HttpMethod.POST, "/api/auth/login", null,
				fixed("{\"username\":\"nobody-sweep\",\"password\":\"wrong-password\"}"), BOTH, true));

		rows.add(adminOnly(HttpMethod.POST, "/api/employees", employeeBody()));
		rows.add(adminOnly(HttpMethod.GET, "/api/employees", none()));
		rows.add(adminOnly(HttpMethod.GET, "/api/employees/{id}", none()));
		rows.add(adminOnly(HttpMethod.PUT, "/api/employees/{id}", employeeUpdateBody()));
		rows.add(adminOnly(HttpMethod.DELETE, "/api/employees/{id}", none()));

		rows.add(adminOnly(HttpMethod.POST, "/api/owners", ownerBody()));
		rows.add(both(HttpMethod.GET, "/api/owners", null, none()));
		rows.add(both(HttpMethod.GET, "/api/owners/{id}", null, none()));
		rows.add(adminOnly(HttpMethod.PUT, "/api/owners/{id}", ownerBody()));
		rows.add(adminOnly(HttpMethod.DELETE, "/api/owners/{id}", none()));

		rows.add(both(HttpMethod.GET, "/api/owners/{ownerId}/pets", null, none()));
		rows.add(adminOnly(HttpMethod.POST, "/api/owners/{ownerId}/pets", petBody()));
		rows.add(both(HttpMethod.GET, "/api/pets", null, none()));
		rows.add(both(HttpMethod.GET, "/api/pets/{id}", null, none()));
		rows.add(adminOnly(HttpMethod.PUT, "/api/pets/{id}", petBody()));
		rows.add(adminOnly(HttpMethod.DELETE, "/api/pets/{id}", none()));
		rows.add(both(HttpMethod.GET, "/api/pets/{petId}/history", null, none()));

		rows.add(adminOnly(HttpMethod.POST, "/api/services", serviceBody()));
		rows.add(both(HttpMethod.GET, "/api/services", null, none()));
		rows.add(both(HttpMethod.GET, "/api/services/{id}", null, none()));
		rows.add(adminOnly(HttpMethod.PUT, "/api/services/{id}", serviceBody()));
		rows.add(adminOnly(HttpMethod.DELETE, "/api/services/{id}", none()));

		rows.add(adminOnly(HttpMethod.POST, "/api/medications", medicationBody()));
		rows.add(both(HttpMethod.GET, "/api/medications", null, none()));
		rows.add(both(HttpMethod.GET, "/api/medications/{id}", null, none()));
		rows.add(adminOnly(HttpMethod.PUT, "/api/medications/{id}", medicationBody()));
		rows.add(adminOnly(HttpMethod.DELETE, "/api/medications/{id}", none()));

		rows.add(both(HttpMethod.GET, "/api/search", "q=sweep", none()));
		rows.add(adminOnly(HttpMethod.GET, "/api/audit-logs", none()));

		rows.add(adminOnly(HttpMethod.POST, "/api/appointments", fixed("{\"petId\":" + ARBITRARY_ID + ",\"vetId\":"
				+ ARBITRARY_ID + ",\"dateTime\":\"2031-01-01T10:00:00\",\"complaint\":\"Sweep\"}")));
		rows.add(both(HttpMethod.GET, "/api/appointments", null, none()));
		rows.add(both(HttpMethod.GET, "/api/appointments/{id}", null, none()));
		rows.add(vetOnly(HttpMethod.PATCH, "/api/appointments/{id}/clinical-notes",
				fixed("{\"diagnosis\":\"Sweep diagnosis\"}")));
		rows.add(both(HttpMethod.POST, "/api/appointments/{id}/transitions", null,
				fixed("{\"targetStatus\":\"CHECKED_IN\"}")));
		rows.add(vetOnly(HttpMethod.POST, "/api/appointments/{id}/line-items",
				fixed("{\"serviceId\":" + ARBITRARY_ID + ",\"quantity\":1}")));
		rows.add(vetOnly(HttpMethod.DELETE, "/api/appointments/{id}/line-items/{itemId}", none()));
		rows.add(vetOnly(HttpMethod.POST, "/api/appointments/{id}/prescriptions", fixed("{\"medicationId\":"
				+ ARBITRARY_ID + ",\"dosage\":\"1 tablet\",\"frequency\":\"daily\",\"courseDays\":3}")));
		rows.add(vetOnly(HttpMethod.DELETE, "/api/appointments/{id}/prescriptions/{prescriptionId}", none()));
		rows.add(adminOnly(HttpMethod.POST, "/api/appointments/{id}/payments", fixed("{\"amount\":1.00}")));
		rows.add(both(HttpMethod.GET, "/api/appointments/{id}/payments", null, none()));
		return rows;
	}

	/** Keys of the table, as {@code METHOD path}. */
	static Set<String> keys() {
		Set<String> keys = new TreeSet<>();
		rows().forEach(row -> keys.add(row.key()));
		return keys;
	}

	/** Variable names do not matter when comparing a mapping with a row: {@code {id}} equals {@code {petId}}. */
	static String normalize(String endpoint) {
		return endpoint.replaceAll("\\{[^}]+}", "{}");
	}

	/**
	 * Fails (naming every endpoint) when a mapped endpoint has no row in the table. {@code mapped} holds
	 * {@code METHOD path} strings as the application declares them.
	 */
	static void assertEveryMappedEndpointHasARow(Collection<String> mapped, Collection<String> tableKeys) {
		Set<String> known = new TreeSet<>();
		tableKeys.forEach(key -> known.add(normalize(key)));
		List<String> missing = mapped.stream().filter(endpoint -> !known.contains(normalize(endpoint))).sorted()
				.toList();
		if (!missing.isEmpty()) {
			throw new AssertionError("Endpoints without a row in the authorization table: " + missing);
		}
	}

	/** The opposite direction: rows whose endpoint is not mapped any more. */
	static List<String> rowsWithoutAMapping(Collection<String> mapped, Collection<String> tableKeys) {
		Set<String> known = new TreeSet<>();
		mapped.forEach(endpoint -> known.add(normalize(endpoint)));
		return tableKeys.stream().filter(key -> !known.contains(normalize(key))).sorted().toList();
	}
}
