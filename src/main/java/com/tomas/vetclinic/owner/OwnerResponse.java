package com.tomas.vetclinic.owner;

import java.time.Instant;

public record OwnerResponse(Long id, String fullName, String phone, String email, boolean deleted, Instant deletedAt,
		Instant createdAt) {

	public static OwnerResponse from(Owner owner) {
		return new OwnerResponse(owner.getId(), owner.getFullName(), owner.getPhone(), owner.getEmail(),
				owner.isDeleted(), owner.getDeletedAt(), owner.getCreatedAt());
	}
}
