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

@Entity
@Table(name = "pets", indexes = { @Index(name = "idx_pets_name", columnList = "name"),
		@Index(name = "idx_pets_chip_number", columnList = "chip_number") })
public class Pet extends BaseEntity {

	@Column(nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Species species;

	private String breed;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Sex sex = Sex.UNKNOWN;

	private LocalDate dateOfBirth;

	@Column(precision = 7, scale = 2)
	private BigDecimal weight;

	private String color;

	@Column(name = "chip_number", unique = true)
	private String chipNumber;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "owner_id", nullable = false)
	private Owner owner;

	@Column(nullable = false)
	private boolean deleted = false;

	private Instant deletedAt;

	protected Pet() {
	}

	public Pet(Owner owner, String name, Species species) {
		this.owner = owner;
		this.name = name;
		this.species = species;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public Species getSpecies() {
		return species;
	}

	public void setSpecies(Species species) {
		this.species = species;
	}

	public String getBreed() {
		return breed;
	}

	public void setBreed(String breed) {
		this.breed = breed;
	}

	public Sex getSex() {
		return sex;
	}

	public void setSex(Sex sex) {
		this.sex = sex;
	}

	public LocalDate getDateOfBirth() {
		return dateOfBirth;
	}

	public void setDateOfBirth(LocalDate dateOfBirth) {
		this.dateOfBirth = dateOfBirth;
	}

	public BigDecimal getWeight() {
		return weight;
	}

	public void setWeight(BigDecimal weight) {
		this.weight = weight;
	}

	public String getColor() {
		return color;
	}

	public void setColor(String color) {
		this.color = color;
	}

	public String getChipNumber() {
		return chipNumber;
	}

	public void setChipNumber(String chipNumber) {
		this.chipNumber = chipNumber;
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

	public void markDeleted() {
		this.deleted = true;
		this.deletedAt = Instant.now();
	}
}
