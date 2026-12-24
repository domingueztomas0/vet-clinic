package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Formats the old and new values of the audit entries that describe a change of the total or the balance. */
final class AuditValues {

	private AuditValues() {
	}

	/** For example {@code total=50.00, balance=50.00}: plain text, both amounts at scale 2. */
	static String totals(BigDecimal total, BigDecimal balance) {
		return "total=" + amount(total) + ", balance=" + amount(balance);
	}

	private static String amount(BigDecimal value) {
		return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
	}
}
