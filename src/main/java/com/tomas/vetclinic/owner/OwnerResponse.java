package com.tomas.vetclinic.owner;

public record OwnerResponse(Long id, String fullName, String phone, String email) {

	public static OwnerResponse from(Owner owner) {
		return new OwnerResponse(owner.getId(), owner.getFullName(), owner.getPhone(), owner.getEmail());
	}
}
