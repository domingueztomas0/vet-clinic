package com.tomas.vetclinic.catalog;

/**
 * Helpers shared by the price-list services.
 */
final class CatalogSupport {

	private CatalogSupport() {
	}

	/**
	 * Builds a lower-case "contains" LIKE pattern, escaping the LIKE wildcards of the user input.
	 */
	static String containsPattern(String name) {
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
