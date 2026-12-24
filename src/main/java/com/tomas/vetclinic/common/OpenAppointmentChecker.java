package com.tomas.vetclinic.common;

/**
 * Answers whether an owner still has appointments that are not finished (rule 9). It lives in {@code common} so the
 * {@code owner} package can ask the question without importing the {@code appointment} package (which already depends
 * on {@code pet} and {@code owner}); the {@code appointment} package provides the implementation.
 */
public interface OpenAppointmentChecker {

	/**
	 * True when any pet of the owner, including soft-deleted pets, has an appointment that is not in a terminal status.
	 */
	boolean ownerHasOpenAppointments(Long ownerId);
}
