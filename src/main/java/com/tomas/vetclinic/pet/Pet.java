package com.tomas.vetclinic.pet;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.tomas.vetclinic.common.BaseEntity;
import com.tomas.vetclinic.owner.Owner;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A patient of the clinic. Pets are never physically deleted.
 */
@Entity
@Table(name = "pets", indexes = {
		@Index(name = "idx_pet_name", columnList = "name"),
		@Index(name = "idx_pet_chip_number", columnList = "chip_number")
})
public class Pet extends BaseEntity {

	@Column(nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Species species;

	private String breed;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Sex sex;

	private LocalDate dateOfBirth;

	@Column(precision = 8, scale = 2)
	private BigDecimal weight;

	private String color;

	@Column(name = "chip_number", unique = true, length = 50)
	private String chipNumber;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "owner_id", nullable = false)
	private Owner owner;

	@Column(nullable = false)
	private boolean deleted = false;

	private Instant deletedAt;

	protected Pet() {
	}

	public Pet(Owner owner) {
		this.owner = owner;
	}

	public void update(String name, Species species, String breed, Sex sex, LocalDate dateOfBirth,
			BigDecimal weight, String color, String chipNumber) {
		this.name = name;
		this.species = species;
		this.breed = breed;
		this.sex = sex;
		this.dateOfBirth = dateOfBirth;
		this.weight = weight;
		this.color = color;
		this.chipNumber = chipNumber;
	}

	public void markDeleted(Instant when) {
		this.deleted = true;
		this.deletedAt = when;
	}

	public String getName() {
		return name;
	}

	public Species getSpecies() {
		return species;
	}

	public String getBreed() {
		return breed;
	}

	public Sex getSex() {
		return sex;
	}

	public LocalDate getDateOfBirth() {
		return dateOfBirth;
	}

	public BigDecimal getWeight() {
		return weight;
	}

	public String getColor() {
		return color;
	}

	public String getChipNumber() {
		return chipNumber;
	}

	public Owner getOwner() {
		return owner;
	}

	public boolean isDeleted() {
		return deleted;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}
}
