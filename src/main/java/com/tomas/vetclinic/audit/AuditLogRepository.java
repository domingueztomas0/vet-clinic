package com.tomas.vetclinic.audit;

import java.time.Instant;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Deliberately not a {@code JpaRepository}: the audit log is append-only, so no update or delete operation is exposed.
 */
public interface AuditLogRepository extends Repository<AuditLog, Long> {

	AuditLog save(AuditLog auditLog);

	/** Newest first. A null parameter means "criterion not given". */
	@Query("""
			select a from AuditLog a
			where (:entityType is null or a.entityType = :entityType)
			  and (:entityId is null or a.entityId = :entityId)
			  and (:action is null or a.action = :action)
			  and (:employeeId is null or a.employeeId = :employeeId)
			  and (:from is null or a.timestamp >= :from)
			  and (:to is null or a.timestamp <= :to)
			order by a.timestamp desc, a.id desc
			""")
	Page<AuditLog> search(@Param("entityType") String entityType, @Param("entityId") Long entityId,
			@Param("action") AuditAction action, @Param("employeeId") Long employeeId,
			@Param("from") Instant from, @Param("to") Instant to, Pageable pageable);
}
