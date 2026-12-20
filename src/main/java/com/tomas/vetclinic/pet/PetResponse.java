package com.tomas.vetclinic.pet;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PetResponse(
		Long id,
		String name,
		Species species,
		String breed,
		Sex sex,
		LocalDate dateOfBirth,
		BigDecimal weight,
		String color,
		String chipNumber,
		Long ownerId) {

	public static PetResponse from(Pet pet) {
		return new PetResponse(pet.getId(), pet.getName(), pet.getSpecies(), pet.getBreed(), pet.getSex(),
				pet.getDateOfBirth(), pet.getWeight(), pet.getColor(), pet.getChipNumber(),
				pet.getOwner().getId());
	}
}
