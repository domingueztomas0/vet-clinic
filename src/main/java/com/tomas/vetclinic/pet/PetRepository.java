package com.tomas.vetclinic.pet;

import java.util.Collection;
import java.util.List;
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

	/**
	 * Active pets of active owners matching the search criteria. Text patterns are lower-case LIKE patterns
	 * ({@code %} when unused); {@code chip} is an exact value or empty when unused.
	 */
	@Query("""
			select p from Pet p join fetch p.owner o
			where p.deleted = false and o.deleted = false
			  and (:useQ = false
			       or lower(p.name) like :q escape '\\'
			       or p.chipNumber = :qExact
			       or lower(o.fullName) like :q escape '\\'
			       or o.phone like :q escape '\\')
			  and lower(o.fullName) like :ownerName escape '\\'
			  and o.phone like :phone escape '\\'
			  and lower(p.name) like :petName escape '\\'
			  and (:chip = '' or p.chipNumber = :chip)
			order by p.name, p.id
			""")
	List<Pet> search(@Param("useQ") boolean useQ, @Param("q") String q, @Param("qExact") String qExact,
			@Param("ownerName") String ownerName, @Param("phone") String phone, @Param("petName") String petName,
			@Param("chip") String chip, Pageable pageable);

	@Query("""
			select p from Pet p
			where p.deleted = false and p.owner.id in :ownerIds
			order by p.name, p.id
			""")
	List<Pet> findActiveByOwnerIds(@Param("ownerIds") Collection<Long> ownerIds);

	boolean existsByChipNumber(String chipNumber);

	boolean existsByChipNumberAndIdNot(String chipNumber, Long id);
}
