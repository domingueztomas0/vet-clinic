package com.tomas.vetclinic.audit;

/**
 * The kinds of changes that write an audit entry.
 */
public enum AuditAction {
	STATUS_CHANGE,
	STATUS_ROLLBACK,
	LINE_ITEM_ADDED,
	LINE_ITEM_REMOVED,
	PAYMENT_REGISTERED
}
