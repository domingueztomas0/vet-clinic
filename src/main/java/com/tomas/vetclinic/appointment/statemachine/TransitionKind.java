package com.tomas.vetclinic.appointment.statemachine;

/**
 * The nature of an accepted status change.
 */
public enum TransitionKind {
	/** A move along an edge of the lifecycle diagram. */
	FORWARD,
	/** A move to CANCELLED. */
	CANCEL,
	/** A move one step back along the reverse of an edge, ADMIN only, with a reason. */
	ROLLBACK
}
