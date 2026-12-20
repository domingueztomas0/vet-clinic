package com.tomas.vetclinic.appointment;

import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.employee.EmployeeRole;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The appointment history of a pet. It also works for soft-deleted pets and pets of soft-deleted owners, because the
 * history must survive soft deletion. A vet sees only their own appointments of the pet.
 */
@Service
public class PetHistoryService {

	private final AppointmentRepository appointmentRepository;
	private final PetRepository petRepository;
	private final CurrentUser currentUser;

	public PetHistoryService(AppointmentRepository appointmentRepository, PetRepository petRepository,
			CurrentUser currentUser) {
		this.appointmentRepository = appointmentRepository;
		this.petRepository = petRepository;
		this.currentUser = currentUser;
	}

	@Transactional(readOnly = true)
	public Page<AppointmentResponse> history(Long petId, Pageable pageable) {
		if (!petRepository.existsById(petId)) {
			throw new NotFoundException("Pet " + petId + " not found");
		}
		Long vetId = currentUser.role() == EmployeeRole.VET ? currentUser.id() : null;
		// The order is fixed (newest first), so any sort requested by the client is ignored.
		Pageable newestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
		return appointmentRepository.findHistory(petId, vetId, newestFirst).map(AppointmentResponse::from);
	}
}
