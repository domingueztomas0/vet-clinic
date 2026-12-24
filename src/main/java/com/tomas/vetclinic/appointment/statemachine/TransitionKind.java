package com.tomas.vetclinic.appointment.statemachine;

/** How an accepted transition is classified: it drives the audit action in the caller. */
public enum TransitionKind {

	/** A move along the normal lifecycle. */
	FORWARD,

	/** A cancellation of an appointment that has not started. */
	CANCEL,

	/** A move back to a previous status (Assumption 10), ADMIN only, with a reason. */
	ROLLBACK
}
