package com.tomas.vetclinic.pet;

import java.time.Clock;

import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PetService {

	private final PetRepository petRepository;
	private final OwnerRepository ownerRepository;
	private final Clock clock;

	public PetService(PetRepository petRepository, OwnerRepository ownerRepository, Clock clock) {
		this.petRepository = petRepository;
		this.ownerRepository = ownerRepository;
		this.clock = clock;
	}

	@Transactional
	public PetResponse create(Long ownerId, PetRequest request) {
		Owner owner = findActiveOwner(ownerId);
		String chip = normalize(request.chipNumber());
		if (chip != null && petRepository.existsByChipNumber(chip)) {
			throw chipTaken(chip);
		}
		Pet pet = new Pet(owner);
		apply(pet, request, chip);
		return PetResponse.from(petRepository.saveAndFlush(pet));
	}

	@Transactional(readOnly = true)
	public PetResponse get(Long id) {
		return PetResponse.from(findActive(id));
	}

	@Transactional(readOnly = true)
	public Page<PetResponse> list(Long ownerId, Pageable pageable) {
		return petRepository.findActive(ownerId, pageable).map(PetResponse::from);
	}

	@Transactional(readOnly = true)
	public Page<PetResponse> listByOwner(Long ownerId, Pageable pageable) {
		findActiveOwner(ownerId);
		return list(ownerId, pageable);
	}

	@Transactional
	public PetResponse update(Long id, PetRequest request) {
		Pet pet = findActive(id);
		String chip = normalize(request.chipNumber());
		if (chip != null && petRepository.existsByChipNumberAndIdNot(chip, id)) {
			throw chipTaken(chip);
		}
		apply(pet, request, chip);
		return PetResponse.from(petRepository.saveAndFlush(pet));
	}

	@Transactional
	public void softDelete(Long id) {
		Pet pet = findActive(id);
		pet.markDeleted(clock.instant());
	}

	private void apply(Pet pet, PetRequest request, String chip) {
		pet.update(request.name().trim(), request.species(), normalize(request.breed()),
				request.sex() == null ? Sex.UNKNOWN : request.sex(), request.dateOfBirth(), request.weight(),
				normalize(request.color()), chip);
	}

	private Owner findActiveOwner(Long ownerId) {
		return ownerRepository.findByIdAndDeletedFalse(ownerId)
				.orElseThrow(() -> new NotFoundException("Owner " + ownerId + " not found"));
	}

	private Pet findActive(Long id) {
		return petRepository.findActiveById(id)
				.orElseThrow(() -> new NotFoundException("Pet " + id + " not found"));
	}

	private ConflictException chipTaken(String chip) {
		return new ConflictException("Chip number '" + chip + "' is already registered to another pet");
	}

	private String normalize(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
