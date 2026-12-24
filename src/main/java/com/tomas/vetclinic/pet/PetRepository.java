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

	/** Counts soft-deleted pets too, because the unique constraint on the chip number still applies to them. */
	boolean existsByChipNumber(String chipNumber);

	boolean existsByChipNumberAndIdNot(String chipNumber, Long id);

	Optional<Pet> findByIdAndDeletedFalse(Long id);

	/** Active pets whose owner is also active. */
	Page<Pet> findByDeletedFalseAndOwnerDeletedFalse(Pageable pageable);

	Page<Pet> findByOwnerIdAndDeletedFalseAndOwnerDeletedFalse(Long ownerId, Pageable pageable);

	/** Active pets of the given owners, used to build the pet summary of search results. */
	List<Pet> findByOwnerIdInAndDeletedFalseOrderByNameAscIdAsc(Collection<Long> ownerIds);

	/**
	 * Search over active pets whose owner is active. An empty pattern or an empty chip means "criterion not given".
	 * The patterns are lower-case LIKE patterns with escaped wildcards, built by the search service. The general
	 * term ({@code q}) matches any of pet name, owner name, owner phone (contains) or chip number (exact).
	 */
	@Query("""
			select p from Pet p join fetch p.owner o
			where p.deleted = false and o.deleted = false
			  and (:qLike = '' or lower(p.name) like :qLike escape '\\'
			       or lower(o.fullName) like :qLike escape '\\'
			       or lower(o.phone) like :qLike escape '\\'
			       or p.chipNumber = :q)
			  and (:ownerNameLike = '' or lower(o.fullName) like :ownerNameLike escape '\\')
			  and (:phoneLike = '' or lower(o.phone) like :phoneLike escape '\\')
			  and (:petNameLike = '' or lower(p.name) like :petNameLike escape '\\')
			  and (:chip = '' or p.chipNumber = :chip)
			order by p.name, p.id
			""")
	List<Pet> search(@Param("q") String q, @Param("qLike") String qLike,
			@Param("ownerNameLike") String ownerNameLike, @Param("phoneLike") String phoneLike,
			@Param("petNameLike") String petNameLike, @Param("chip") String chip, Pageable pageable);
}
