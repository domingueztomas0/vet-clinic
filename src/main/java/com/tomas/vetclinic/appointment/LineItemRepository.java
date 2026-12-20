package com.tomas.vetclinic.appointment;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LineItemRepository extends JpaRepository<LineItem, Long> {

	boolean existsByServiceId(Long serviceId);

	boolean existsByMedicationId(Long medicationId);
}
