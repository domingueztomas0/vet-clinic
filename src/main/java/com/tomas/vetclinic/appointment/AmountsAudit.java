package com.tomas.vetclinic.appointment;

/**
 * Formats the old and new values of audit entries that describe a change of the total or the balance.
 */
final class AmountsAudit {

	private AmountsAudit() {
	}

	static String describe(Appointment appointment) {
		return "total=" + appointment.getTotal().toPlainString() + "; balance="
				+ appointment.getBalance().toPlainString();
	}
}
