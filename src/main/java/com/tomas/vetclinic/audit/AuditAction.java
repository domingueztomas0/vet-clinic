package com.tomas.vetclinic.audit;

public enum AuditAction {
	STATUS_CHANGE,
	STATUS_ROLLBACK,
	LINE_ITEM_ADDED,
	LINE_ITEM_REMOVED,
	PAYMENT_REGISTERED
}
