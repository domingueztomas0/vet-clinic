package com.tomas.vetclinic.audit;

import java.time.Clock;
import java.time.Instant;

import com.tomas.vetclinic.common.BadRequestException;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

	private final AuditLogRepository auditLogRepository;
	private final CurrentUser currentUser;
	private final Clock clock;

	public AuditService(AuditLogRepository auditLogRepository, CurrentUser currentUser, Clock clock) {
		this.auditLogRepository = auditLogRepository;
		this.currentUser = currentUser;
		this.clock = clock;
	}

	/**
	 * Appends an entry attributed to the authenticated employee. It must run inside the caller's transaction, so the
	 * entry and the change it describes commit or roll back together.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public AuditLog record(String entityType, Long entityId, AuditAction action, String oldValue, String newValue) {
		return auditLogRepository.save(new AuditLog(entityType, entityId, action, oldValue, newValue,
				currentUser.id(), currentUser.username(), Instant.now(clock)));
	}

	@Transactional(readOnly = true)
	public Page<AuditLog> search(String entityType, Long entityId, AuditAction action, Long employeeId, Instant from,
			Instant to, Pageable pageable) {
		if (from != null && to != null && from.isAfter(to)) {
			throw new BadRequestException("'from' must not be after 'to'");
		}
		String type = entityType == null || entityType.isBlank() ? null : entityType.trim();
		return auditLogRepository.search(type, entityId, action, employeeId, from, to, pageable);
	}
}
