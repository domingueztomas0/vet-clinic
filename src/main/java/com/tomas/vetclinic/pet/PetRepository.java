package com.tomas.vetclinic.pet;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PetRepository extends JpaRepository<Pet, Long> {

	/** Counts soft-deleted pets too, because the unique constraint on the chip number still applies to them. */
	boolean existsByChipNumber(String chipNumber);

	boolean existsByChipNumberAndIdNot(String chipNumber, Long id);

	Optional<Pet> findByIdAndDeletedFalse(Long id);

	/** Active pets whose owner is also active. */
	Page<Pet> findByDeletedFalseAndOwnerDeletedFalse(Pageable pageable);

	Page<Pet> findByOwnerIdAndDeletedFalseAndOwnerDeletedFalse(Long ownerId, Pageable pageable);
}
