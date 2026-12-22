package com.tomas.vetclinic.common;

/**
 * Helpers for normalizing text input shared across features.
 */
public final class TextSupport {

	private TextSupport() {
	}

	/**
	 * Trims the value, and returns null when it is null or blank.
	 */
	public static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
