package com.tomas.vetclinic.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MedicationRepository extends JpaRepository<Medication, Long> {

	boolean existsBySku(String sku);

	boolean existsBySkuAndIdNot(String sku, Long id);

	@Query("select m from Medication m where lower(m.name) like :pattern escape '\\'")
	Page<Medication> searchByName(@Param("pattern") String pattern, Pageable pageable);
}
