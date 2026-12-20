package com.tomas.vetclinic.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServiceItemRepository extends JpaRepository<ServiceItem, Long> {

	boolean existsByCode(String code);

	boolean existsByCodeAndIdNot(String code, Long id);

	@Query("select s from ServiceItem s where lower(s.name) like :pattern escape '\\'")
	Page<ServiceItem> searchByName(@Param("pattern") String pattern, Pageable pageable);
}
