package com.tomas.vetclinic.pet;

import java.util.Set;

import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.SortProperties;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PetService {

	private static final Set<String> SORTABLE = Set.of("id", "name", "species", "breed", "sex", "dateOfBirth",
			"weight", "color", "chipNumber", "owner.id", "createdAt");

	private final PetRepository petRepository;

	private final OwnerService ownerService;

	public PetService(PetRepository petRepository, OwnerService ownerService) {
		this.petRepository = petRepository;
		this.ownerService = ownerService;
	}

	/** Creates a pet for an active owner. A missing or soft-deleted owner gives a 404. */
	@Transactional
	public Pet create(Long ownerId, PetRequest request) {
		Owner owner = ownerService.get(ownerId);
		String chipNumber = normalize(request.chipNumber());
		if (chipNumber != null && petRepository.existsByChipNumber(chipNumber)) {
			throw chipExists(chipNumber);
		}
		Pet pet = new Pet(owner, request.name().trim(), request.species());
		apply(pet, request, chipNumber);
		return petRepository.saveAndFlush(pet);
	}

	/** Returns an active pet, or throws {@link NotFoundException} when it is missing or soft-deleted. */
	@Transactional(readOnly = true)
	public Pet get(Long id) {
		return petRepository.findByIdAndDeletedFalse(id)
				.orElseThrow(() -> new NotFoundException("Pet " + id + " not found"));
	}

	/**
	 * Returns the pet whatever its flags: soft-deleted pets, and pets of soft-deleted owners, are included. Throws
	 * {@link NotFoundException} only when no row exists. Callers read lazy associations inside their own transaction.
	 */
	@Transactional(readOnly = true)
	public Pet getIncludingDeleted(Long id) {
		return petRepository.findById(id).orElseThrow(() -> new NotFoundException("Pet " + id + " not found"));
	}

	/** Lists active pets of active owners, optionally restricted to one owner. */
	@Transactional(readOnly = true)
	public Page<Pet> list(Long ownerId, Pageable pageable) {
		SortProperties.validate(pageable, SORTABLE);
		if (ownerId == null) {
			return petRepository.findByDeletedFalseAndOwnerDeletedFalse(pageable);
		}
		return petRepository.findByOwnerIdAndDeletedFalseAndOwnerDeletedFalse(ownerId, pageable);
	}

	/** Lists the active pets of one owner. A missing or soft-deleted owner gives a 404. */
	@Transactional(readOnly = true)
	public Page<Pet> listByOwner(Long ownerId, Pageable pageable) {
		Owner owner = ownerService.get(ownerId);
		return list(owner.getId(), pageable);
	}

	@Transactional
	public Pet update(Long id, PetRequest request) {
		Pet pet = get(id);
		String chipNumber = normalize(request.chipNumber());
		if (chipNumber != null && petRepository.existsByChipNumberAndIdNot(chipNumber, id)) {
			throw chipExists(chipNumber);
		}
		pet.setName(request.name().trim());
		pet.setSpecies(request.species());
		apply(pet, request, chipNumber);
		return petRepository.saveAndFlush(pet);
	}

	@Transactional
	public Pet softDelete(Long id) {
		Pet pet = get(id);
		pet.markDeleted();
		return petRepository.saveAndFlush(pet);
	}

	private void apply(Pet pet, PetRequest request, String chipNumber) {
		pet.setBreed(normalize(request.breed()));
		pet.setSex(request.sex() == null ? Sex.UNKNOWN : request.sex());
		pet.setDateOfBirth(request.dateOfBirth());
		pet.setWeight(request.weight());
		pet.setColor(normalize(request.color()));
		pet.setChipNumber(chipNumber);
	}

	private String normalize(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	private ConflictException chipExists(String chipNumber) {
		return new ConflictException("A pet with chip number " + chipNumber + " already exists");
	}
}
