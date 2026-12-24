package com.tomas.vetclinic.search;

import com.tomas.vetclinic.owner.Owner;

public record OwnerSummary(Long id, String fullName, String phone, String email) {

	static OwnerSummary from(Owner owner) {
		return new OwnerSummary(owner.getId(), owner.getFullName(), owner.getPhone(), owner.getEmail());
	}
}
