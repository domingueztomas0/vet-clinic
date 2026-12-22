package com.tomas.vetclinic.audit;

import java.time.Clock;
import java.time.Instant;

import com.tomas.vetclinic.common.TextSupport;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records audit entries. {@link #record} must be called inside the transaction of the change it describes, so that
 * the entry and the change commit or roll back together.
 */
@Service
public class AuditService {

	private final AuditLogRepository repository;
	private final CurrentUser currentUser;
	private final Clock clock;

	public AuditService(AuditLogRepository repository, CurrentUser currentUser, Clock clock) {
		this.repository = repository;
		this.currentUser = currentUser;
		this.clock = clock;
	}

	/**
	 * Appends one entry for the current employee. Fails when there is no surrounding transaction.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public AuditLog record(String entityType, Long entityId, AuditAction action, String oldValue, String newValue) {
		AuditLog entry = new AuditLog(entityType, entityId, action, oldValue, newValue,
				currentUser.id(), currentUser.username(), clock.instant());
		return repository.save(entry);
	}

	@Transactional(readOnly = true)
	public Page<AuditLogResponse> search(String entityType, Long entityId, AuditAction action, Long employeeId,
			Instant from, Instant to, Pageable pageable) {
		String type = TextSupport.blankToNull(entityType);
		return repository.search(type, entityId, action, employeeId, from, to, pageable)
				.map(AuditLogResponse::from);
	}
}
