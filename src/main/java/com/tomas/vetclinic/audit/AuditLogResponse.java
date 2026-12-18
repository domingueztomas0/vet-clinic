package com.tomas.vetclinic.audit;

import java.time.Instant;

public record AuditLogResponse(
		Long id,
		String entityType,
		Long entityId,
		AuditAction action,
		String oldValue,
		String newValue,
		Long employeeId,
		String employeeUsername,
		Instant timestamp) {

	static AuditLogResponse from(AuditLog log) {
		return new AuditLogResponse(log.getId(), log.getEntityType(), log.getEntityId(), log.getAction(),
				log.getOldValue(), log.getNewValue(), log.getEmployeeId(), log.getEmployeeUsername(),
				log.getTimestamp());
	}
}
