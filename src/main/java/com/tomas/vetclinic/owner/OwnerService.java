package com.tomas.vetclinic.owner;

import java.util.Set;

import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.OpenAppointmentChecker;
import com.tomas.vetclinic.common.SortProperties;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OwnerService {

	private static final Set<String> SORTABLE = Set.of("id", "fullName", "phone", "email", "createdAt");

	private final OwnerRepository ownerRepository;

	private final OpenAppointmentChecker openAppointmentChecker;

	public OwnerService(OwnerRepository ownerRepository, OpenAppointmentChecker openAppointmentChecker) {
		this.ownerRepository = ownerRepository;
		this.openAppointmentChecker = openAppointmentChecker;
	}

	@Transactional
	public Owner create(OwnerRequest request) {
		String phone = request.phone().trim();
		if (ownerRepository.existsByPhone(phone)) {
			throw phoneExists(phone);
		}
		return ownerRepository.saveAndFlush(new Owner(request.fullName().trim(), phone, normalizeEmail(request.email())));
	}

	/** Returns an active owner, or throws {@link NotFoundException} when it is missing or soft-deleted. */
	@Transactional(readOnly = true)
	public Owner get(Long id) {
		return ownerRepository.findByIdAndDeletedFalse(id)
				.orElseThrow(() -> new NotFoundException("Owner " + id + " not found"));
	}

	@Transactional(readOnly = true)
	public Page<Owner> list(Pageable pageable) {
		SortProperties.validate(pageable, SORTABLE);
		return ownerRepository.findByDeletedFalse(pageable);
	}

	@Transactional
	public Owner update(Long id, OwnerRequest request) {
		Owner owner = get(id);
		String phone = request.phone().trim();
		if (ownerRepository.existsByPhoneAndIdNot(phone, id)) {
			throw phoneExists(phone);
		}
		owner.setFullName(request.fullName().trim());
		owner.setPhone(phone);
		owner.setEmail(normalizeEmail(request.email()));
		return ownerRepository.saveAndFlush(owner);
	}

	/**
	 * Soft-deletes an owner. Rule 9: an owner cannot be deleted while any of their pets (soft-deleted pets included)
	 * has an appointment that is not finished, which gives a 409 and leaves the owner active.
	 */
	@Transactional
	public Owner softDelete(Long id) {
		Owner owner = get(id);
		if (openAppointmentChecker.ownerHasOpenAppointments(id)) {
			throw new ConflictException("Owner " + id + " has open appointments and cannot be deleted");
		}
		owner.markDeleted();
		return ownerRepository.saveAndFlush(owner);
	}

	private String normalizeEmail(String email) {
		return email == null || email.isBlank() ? null : email.trim();
	}

	private ConflictException phoneExists(String phone) {
		return new ConflictException("An owner with phone " + phone + " already exists");
	}
}
