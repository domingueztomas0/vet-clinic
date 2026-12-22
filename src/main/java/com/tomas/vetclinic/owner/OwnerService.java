package com.tomas.vetclinic.owner;

import java.time.Clock;

import com.tomas.vetclinic.appointment.AppointmentRepository;
import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.TextSupport;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OwnerService {

	private final OwnerRepository ownerRepository;
	private final AppointmentRepository appointmentRepository;
	private final AppointmentStateMachine stateMachine;
	private final Clock clock;

	public OwnerService(OwnerRepository ownerRepository, AppointmentRepository appointmentRepository,
			AppointmentStateMachine stateMachine, Clock clock) {
		this.ownerRepository = ownerRepository;
		this.appointmentRepository = appointmentRepository;
		this.stateMachine = stateMachine;
		this.clock = clock;
	}

	@Transactional
	public OwnerResponse create(OwnerRequest request) {
		String phone = request.phone().trim();
		if (ownerRepository.existsByPhone(phone)) {
			throw phoneTaken(phone);
		}
		Owner owner = new Owner(request.fullName().trim(), phone, TextSupport.blankToNull(request.email()));
		return OwnerResponse.from(ownerRepository.saveAndFlush(owner));
	}

	@Transactional(readOnly = true)
	public OwnerResponse get(Long id) {
		return OwnerResponse.from(findActive(id));
	}

	@Transactional(readOnly = true)
	public Page<OwnerResponse> list(Pageable pageable) {
		return ownerRepository.findByDeletedFalse(pageable).map(OwnerResponse::from);
	}

	@Transactional
	public OwnerResponse update(Long id, OwnerRequest request) {
		Owner owner = findActive(id);
		String phone = request.phone().trim();
		if (ownerRepository.existsByPhoneAndIdNot(phone, id)) {
			throw phoneTaken(phone);
		}
		owner.update(request.fullName().trim(), phone, TextSupport.blankToNull(request.email()));
		return OwnerResponse.from(ownerRepository.saveAndFlush(owner));
	}

	/**
	 * Soft-deletes an owner. It is rejected with 409 while any pet of the owner has an appointment that is neither
	 * closed nor cancelled.
	 */
	@Transactional
	public void softDelete(Long id) {
		Owner owner = findActive(id);
		if (appointmentRepository.existsOpenForOwner(id, stateMachine.terminalStatuses())) {
			throw new ConflictException("Owner " + id + " has pets with open appointments and cannot be deleted");
		}
		owner.markDeleted(clock.instant());
	}

	private Owner findActive(Long id) {
		return ownerRepository.findByIdAndDeletedFalse(id)
				.orElseThrow(() -> new NotFoundException("Owner " + id + " not found"));
	}

	private ConflictException phoneTaken(String phone) {
		return new ConflictException("Phone '" + phone + "' is already registered to another owner");
	}
}
