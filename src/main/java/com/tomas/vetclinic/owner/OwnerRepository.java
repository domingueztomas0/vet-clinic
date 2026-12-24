package com.tomas.vetclinic.owner;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OwnerRepository extends JpaRepository<Owner, Long> {

	/** Counts soft-deleted owners too, because the unique constraint on phone still applies to them. */
	boolean existsByPhone(String phone);

	boolean existsByPhoneAndIdNot(String phone, Long id);

	Optional<Owner> findByIdAndDeletedFalse(Long id);

	Page<Owner> findByDeletedFalse(Pageable pageable);

	/**
	 * Search over active owners. An empty pattern or an empty chip means "criterion not given". The general term
	 * ({@code q}) matches the owner name or phone (contains), or one of the owner's active pets by name (contains)
	 * or chip number (exact). The pet criteria narrow owners to those having an active pet that matches.
	 */
	@Query("""
			select o from Owner o
			where o.deleted = false
			  and (:qLike = '' or lower(o.fullName) like :qLike escape '\\'
			       or lower(o.phone) like :qLike escape '\\'
			       or exists (select p.id from Pet p where p.owner = o and p.deleted = false
			                  and (lower(p.name) like :qLike escape '\\' or p.chipNumber = :q)))
			  and (:ownerNameLike = '' or lower(o.fullName) like :ownerNameLike escape '\\')
			  and (:phoneLike = '' or lower(o.phone) like :phoneLike escape '\\')
			  and (:petNameLike = '' or exists (select p.id from Pet p where p.owner = o and p.deleted = false
			                  and lower(p.name) like :petNameLike escape '\\'))
			  and (:chip = '' or exists (select p.id from Pet p where p.owner = o and p.deleted = false
			                  and p.chipNumber = :chip))
			order by o.fullName, o.id
			""")
	List<Owner> search(@Param("q") String q, @Param("qLike") String qLike,
			@Param("ownerNameLike") String ownerNameLike, @Param("phoneLike") String phoneLike,
			@Param("petNameLike") String petNameLike, @Param("chip") String chip, Pageable pageable);
}
