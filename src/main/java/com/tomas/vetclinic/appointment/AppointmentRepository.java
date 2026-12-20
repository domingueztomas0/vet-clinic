package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

	@Query("""
			select a from Appointment a
			join fetch a.pet join fetch a.vet join fetch a.responsibleAdmin
			where a.id = :id
			""")
	Optional<Appointment> findDetailedById(@Param("id") Long id);

	/**
	 * Loads the appointment for a change of its line items or prescriptions. The forced version increment makes two
	 * concurrent changes of the same appointment conflict (the second one fails with an optimistic lock error), so
	 * the total and its audit entries cannot be lost or mixed up.
	 */
	@Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
	@Query("select a from Appointment a where a.id = :id")
	Optional<Appointment> findForUpdateById(@Param("id") Long id);

	/** True when any pet of the owner has an appointment whose status is not one of the given closed statuses. */
	@Query("""
			select count(a) > 0 from Appointment a
			where a.pet.owner.id = :ownerId and a.status not in :closedStatuses
			""")
	boolean existsOpenForOwner(@Param("ownerId") Long ownerId,
			@Param("closedStatuses") Collection<AppointmentStatus> closedStatuses);

	/** The appointments of a pet, newest first. A null vet id means all vets. */
	@Query(value = """
			select a from Appointment a
			join fetch a.pet join fetch a.vet join fetch a.responsibleAdmin
			where a.pet.id = :petId and (:vetId is null or a.vet.id = :vetId)
			order by a.dateTime desc, a.id desc
			""", countQuery = """
			select count(a) from Appointment a
			where a.pet.id = :petId and (:vetId is null or a.vet.id = :vetId)
			""")
	Page<Appointment> findHistory(@Param("petId") Long petId, @Param("vetId") Long vetId, Pageable pageable);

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
