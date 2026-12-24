package com.tomas.vetclinic.search;

import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.Species;

public record PetSummary(Long id, String name, Species species, String breed, String chipNumber) {

	static PetSummary from(Pet pet) {
		return new PetSummary(pet.getId(), pet.getName(), pet.getSpecies(), pet.getBreed(), pet.getChipNumber());
	}
}
