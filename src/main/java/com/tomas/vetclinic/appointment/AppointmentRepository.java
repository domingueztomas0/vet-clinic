package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

	/** Every filter is optional (null means "not given"). The date range is inclusive on both ends. */
	@EntityGraph(attributePaths = { "pet", "pet.owner", "vet", "responsibleAdmin" })
	@Query("""
			select a from Appointment a
			where (:from is null or a.dateTime >= :from)
			  and (:to is null or a.dateTime <= :to)
			  and (:vetId is null or a.vet.id = :vetId)
			  and (:petId is null or a.pet.id = :petId)
			  and (:status is null or a.status = :status)
			""")
	Page<Appointment> search(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
			@Param("vetId") Long vetId, @Param("petId") Long petId, @Param("status") AppointmentStatus status,
			Pageable pageable);
}
