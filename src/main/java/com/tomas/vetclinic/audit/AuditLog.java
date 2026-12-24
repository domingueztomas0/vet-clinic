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
 * Append-only record of a change. The acting employee is stored as an id and username snapshot, not as a foreign key,
 * so rows survive later changes to the employee.
 */
@Entity
@Immutable
@Table(name = "audit_logs", indexes = {
		@Index(name = "idx_audit_logs_entity", columnList = "entity_type, entity_id") })
public class AuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "entity_type", nullable = false, length = 50, updatable = false)
	private String entityType;

	@Column(name = "entity_id", nullable = false, updatable = false)
	private Long entityId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 40, updatable = false)
	private AuditAction action;

	@Column(length = 2000, updatable = false)
	private String oldValue;

	@Column(length = 2000, updatable = false)
	private String newValue;

	@Column(nullable = false, updatable = false)
	private Long employeeId;

	@Column(nullable = false, updatable = false)
	private String employeeUsername;

	@Column(nullable = false, updatable = false)
	private Instant timestamp;

	protected AuditLog() {
	}

	public AuditLog(String entityType, Long entityId, AuditAction action, String oldValue, String newValue,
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
