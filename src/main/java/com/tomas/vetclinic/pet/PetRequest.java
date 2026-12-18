package com.tomas.vetclinic.pet;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record PetRequest(
		@NotBlank @Size(max = 255) String name,
		@NotNull Species species,
		@Size(max = 255) String breed,
		Sex sex,
		@PastOrPresent LocalDate dateOfBirth,
		@Positive @Digits(integer = 6, fraction = 2) BigDecimal weight,
		@Size(max = 255) String color,
		@Size(max = 50) String chipNumber) {
}
