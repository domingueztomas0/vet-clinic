package com.tomas.vetclinic.owner;

import java.time.Instant;

import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * A client of the clinic who owns one or more pets. Owners are never physically deleted.
 */
@Entity
@Table(name = "owners", indexes = @Index(name = "idx_owner_phone", columnList = "phone"))
public class Owner extends BaseEntity {

	@Column(nullable = false)
	private String fullName;

	@Column(nullable = false, unique = true, length = 30)
	private String phone;

	private String email;

	@Column(nullable = false)
	private boolean deleted = false;

	private Instant deletedAt;

	protected Owner() {
	}

	public Owner(String fullName, String phone, String email) {
		this.fullName = fullName;
		this.phone = phone;
		this.email = email;
	}

	public String getFullName() {
		return fullName;
	}

	public String getPhone() {
		return phone;
	}

	public String getEmail() {
		return email;
	}

	public boolean isDeleted() {
		return deleted;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public void update(String fullName, String phone, String email) {
		this.fullName = fullName;
		this.phone = phone;
		this.email = email;
	}

	public void markDeleted(Instant when) {
		this.deleted = true;
		this.deletedAt = when;
	}
}
