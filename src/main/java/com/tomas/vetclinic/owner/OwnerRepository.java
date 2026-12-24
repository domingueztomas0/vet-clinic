package com.tomas.vetclinic.owner;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OwnerRepository extends JpaRepository<Owner, Long> {

	/** Counts soft-deleted owners too, because the unique constraint on phone still applies to them. */
	boolean existsByPhone(String phone);

	boolean existsByPhoneAndIdNot(String phone, Long id);

	Optional<Owner> findByIdAndDeletedFalse(Long id);

	Page<Owner> findByDeletedFalse(Pageable pageable);
}
