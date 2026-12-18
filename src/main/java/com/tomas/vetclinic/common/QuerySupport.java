package com.tomas.vetclinic.common;

/**
 * Helpers for building query parameters shared across features.
 */
public final class QuerySupport {

	private QuerySupport() {
	}

	/**
	 * Builds a lower-case "contains" LIKE pattern, escaping the LIKE wildcards of the user input.
	 */
	public static String containsPattern(String name) {
		if (name == null || name.isBlank()) {
			return "%";
		}
		String escaped = name.trim().toLowerCase()
				.replace("\\", "\\\\")
				.replace("%", "\\%")
				.replace("_", "\\_");
		return "%" + escaped + "%";
	}
}
