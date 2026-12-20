package com.tomas.vetclinic.audit;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * An append-only record of a change. Rows are never updated or deleted: the entity is immutable and has no setters.
 */
@Entity
@Immutable
@Table(name = "audit_logs", indexes = {
		@Index(name = "idx_audit_entity", columnList = "entity_type, entity_id")
})
public class AuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "entity_type", nullable = false, length = 50)
	private String entityType;

	@Column(name = "entity_id", nullable = false)
	private Long entityId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private AuditAction action;

	@Column(length = 1000)
	private String oldValue;

	@Column(length = 1000)
	private String newValue;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	@Column(nullable = false, length = 50)
	private String employeeUsername;

	@Column(nullable = false)
	private Instant timestamp;

	protected AuditLog() {
	}

	AuditLog(String entityType, Long entityId, AuditAction action, String oldValue, String newValue,
			Long employeeId, String employeeUsername, Instant timestamp) {
		this.entityType = entityType;
		this.entityId = entityId;
		this.action = action;
		this.oldValue = oldValue;
		this.newValue = newValue;
		this.employeeId = employeeId;
		this.employeeUsername = employeeUsername;
		this.timestamp = timestamp;
	}

	public Long getId() {
		return id;
	}

	public String getEntityType() {
		return entityType;
	}

	public Long getEntityId() {
		return entityId;
	}

	public AuditAction getAction() {
		return action;
	}

	public String getOldValue() {
		return oldValue;
	}

	public String getNewValue() {
		return newValue;
	}

	public Long getEmployeeId() {
		return employeeId;
	}

	public String getEmployeeUsername() {
		return employeeUsername;
	}

	public Instant getTimestamp() {
		return timestamp;
	}
}
