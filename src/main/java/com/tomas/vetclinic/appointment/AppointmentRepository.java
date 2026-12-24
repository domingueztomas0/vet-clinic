package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

	/**
	 * Loads the appointment and forces a version increment when the transaction commits, even though the appointment
	 * row itself is not changed (child rows of an inverse collection do not bump the parent's version). A concurrent
	 * transition or payment on the same appointment then fails with an optimistic-lock error.
	 */
	@Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
	@Query("select a from Appointment a where a.id = :id")
	Optional<Appointment> findByIdForVersionIncrement(@Param("id") Long id);

	/**
	 * True when a pet of the owner (soft-deleted pets included) has an appointment in one of the given statuses. The
	 * statuses come from the state machine; no status is named in the query.
	 */
	@Query("""
			select count(a) > 0 from Appointment a where a.pet.owner.id = :ownerId and a.status in :statuses
			""")
	boolean existsByOwnerIdAndStatusIn(@Param("ownerId") Long ownerId,
			@Param("statuses") Collection<AppointmentStatus> statuses);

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
