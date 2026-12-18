package com.tomas.vetclinic.appointment;

/**
 * Lifecycle status of an appointment. The allowed moves between statuses are decided by the state machine.
 */
public enum AppointmentStatus {
	BOOKED,
	CHECKED_IN,
	IN_PROGRESS,
	ON_HOLD,
	READY,
	PAID,
	CLOSED,
	CANCELLED
}
