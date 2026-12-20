package com.tomas.vetclinic.appointment;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

	boolean existsByMedicationId(Long medicationId);
}
