package com.tomas.vetclinic.pet;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Body for creating and fully updating a pet. Breed, sex, date of birth, weight, color and chip number are optional;
 * a missing sex is stored as {@code UNKNOWN}.
 */
public record PetRequest(
		@NotBlank(message = "must not be blank") @Size(max = 255, message = "must be at most 255 characters") String name,
		@NotNull(message = "must not be null") Species species,
		@Size(max = 255, message = "must be at most 255 characters") String breed,
		Sex sex,
		@PastOrPresent(message = "must not be in the future") LocalDate dateOfBirth,
		@Positive(message = "must be positive") @Digits(integer = 5, fraction = 2, message = "must have at most 5 integer and 2 fraction digits") BigDecimal weight,
		@Size(max = 255, message = "must be at most 255 characters") String color,
		@Size(max = 64, message = "must be at most 64 characters") String chipNumber) {
}
