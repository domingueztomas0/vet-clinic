package com.tomas.vetclinic.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MedicationRepository extends JpaRepository<Medication, Long> {

	boolean existsBySku(String sku);

	boolean existsBySkuAndIdNot(String sku, Long id);

	Page<Medication> findByNameContainingIgnoreCase(String name, Pageable pageable);

	/**
	 * True when a line item or a prescription uses the medication. The entities are named in the query only, so the
	 * catalog package has no compile-time dependency on the appointment package.
	 */
	@Query("""
			select (exists (select 1 from LineItem li where li.medication.id = :id)
			        or exists (select 1 from Prescription p where p.medication.id = :id))
			from Medication m where m.id = :id
			""")
	boolean isReferenced(@Param("id") Long id);
}
