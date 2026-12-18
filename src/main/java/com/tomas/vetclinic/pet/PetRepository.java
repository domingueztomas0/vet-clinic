package com.tomas.vetclinic.pet;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PetRepository extends JpaRepository<Pet, Long> {

	@Query("select p from Pet p where p.id = :id and p.deleted = false and p.owner.deleted = false")
	Optional<Pet> findActiveById(@Param("id") Long id);

	@Query(value = """
			select p from Pet p join fetch p.owner o
			where p.deleted = false and o.deleted = false
			  and (:ownerId is null or o.id = :ownerId)
			""", countQuery = """
			select count(p) from Pet p
			where p.deleted = false and p.owner.deleted = false
			  and (:ownerId is null or p.owner.id = :ownerId)
			""")
	Page<Pet> findActive(@Param("ownerId") Long ownerId, Pageable pageable);

	boolean existsByChipNumber(String chipNumber);

	boolean existsByChipNumberAndIdNot(String chipNumber, Long id);
}
