package com.tomas.vetclinic.owner;

import java.util.Set;

import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.SortProperties;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OwnerService {

	private static final Set<String> SORTABLE = Set.of("id", "fullName", "phone", "email", "createdAt");

	private final OwnerRepository ownerRepository;

	public OwnerService(OwnerRepository ownerRepository) {
		this.ownerRepository = ownerRepository;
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
	 * Soft-deletes an owner. This is the single place where the "owner with active appointments" guard (rule 9) is
	 * added later.
	 */
	@Transactional
	public Owner softDelete(Long id) {
		Owner owner = get(id);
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
