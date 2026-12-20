package com.tomas.vetclinic.search;

import java.util.List;

import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.Species;

/**
 * Grouped search result: matching pets (with owner summary) and matching owners (with pet summary).
 */
public record SearchResponse(List<PetMatch> pets, List<OwnerMatch> owners) {

	public record OwnerSummary(Long id, String fullName, String phone) {

		static OwnerSummary from(Owner owner) {
			return new OwnerSummary(owner.getId(), owner.getFullName(), owner.getPhone());
		}
	}

	public record PetSummary(Long id, String name, Species species, String chipNumber) {

		static PetSummary from(Pet pet) {
			return new PetSummary(pet.getId(), pet.getName(), pet.getSpecies(), pet.getChipNumber());
		}
	}

	public record PetMatch(Long id, String name, Species species, String breed, String chipNumber,
			OwnerSummary owner) {

		static PetMatch from(Pet pet) {
			return new PetMatch(pet.getId(), pet.getName(), pet.getSpecies(), pet.getBreed(), pet.getChipNumber(),
					OwnerSummary.from(pet.getOwner()));
		}
	}

	public record OwnerMatch(Long id, String fullName, String phone, String email, List<PetSummary> pets) {

		static OwnerMatch from(Owner owner, List<Pet> pets) {
			return new OwnerMatch(owner.getId(), owner.getFullName(), owner.getPhone(), owner.getEmail(),
					pets.stream().map(PetSummary::from).toList());
		}
	}
}
