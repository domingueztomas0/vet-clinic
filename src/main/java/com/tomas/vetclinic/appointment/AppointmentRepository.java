package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

	@Query("""
			select a from Appointment a
			join fetch a.pet join fetch a.vet join fetch a.responsibleAdmin
			where a.id = :id
			""")
	Optional<Appointment> findDetailedById(@Param("id") Long id);

	@Query(value = """
			select a from Appointment a
			join fetch a.pet join fetch a.vet join fetch a.responsibleAdmin
			where (:from is null or a.dateTime >= :from)
			  and (:to is null or a.dateTime <= :to)
			  and (:vetId is null or a.vet.id = :vetId)
			  and (:petId is null or a.pet.id = :petId)
			  and (:status is null or a.status = :status)
			""", countQuery = """
			select count(a) from Appointment a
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
