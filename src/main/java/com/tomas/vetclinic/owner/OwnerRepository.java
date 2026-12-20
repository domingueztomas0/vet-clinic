package com.tomas.vetclinic.owner;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OwnerRepository extends JpaRepository<Owner, Long> {

	Optional<Owner> findByIdAndDeletedFalse(Long id);

	Page<Owner> findByDeletedFalse(Pageable pageable);

	/**
	 * Active owners matching the search criteria. Text patterns are lower-case LIKE patterns ({@code %} when
	 * unused); {@code chip} is an exact value or empty when unused. Pet criteria match active pets only.
	 */
	@Query("""
			select o from Owner o
			where o.deleted = false
			  and (:useQ = false
			       or lower(o.fullName) like :q escape '\\'
			       or o.phone like :q escape '\\')
			  and lower(o.fullName) like :ownerName escape '\\'
			  and o.phone like :phone escape '\\'
			  and (:petName = '%' or exists (select 1 from Pet p where p.owner = o and p.deleted = false
			       and lower(p.name) like :petName escape '\\'))
			  and (:chip = '' or exists (select 1 from Pet p where p.owner = o and p.deleted = false
			       and p.chipNumber = :chip))
			order by o.fullName, o.id
			""")
	List<Owner> search(@Param("useQ") boolean useQ, @Param("q") String q, @Param("ownerName") String ownerName,
			@Param("phone") String phone, @Param("petName") String petName, @Param("chip") String chip,
			Pageable pageable);

	boolean existsByPhone(String phone);

	boolean existsByPhoneAndIdNot(String phone, Long id);
}
