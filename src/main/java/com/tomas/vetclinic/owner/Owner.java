package com.tomas.vetclinic.owner;

import java.time.Instant;

import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "owners", indexes = @Index(name = "idx_owners_phone", columnList = "phone"))
public class Owner extends BaseEntity {

	@Column(nullable = false)
	private String fullName;

	@Column(nullable = false, unique = true)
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

	public void setFullName(String fullName) {
		this.fullName = fullName;
	}

	public String getPhone() {
		return phone;
	}

	public void setPhone(String phone) {
		this.phone = phone;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public boolean isDeleted() {
		return deleted;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public void markDeleted() {
		this.deleted = true;
		this.deletedAt = Instant.now();
	}
}
