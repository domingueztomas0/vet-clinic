package com.tomas.vetclinic.pet;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PetController {

	private final PetService petService;

	public PetController(PetService petService) {
		this.petService = petService;
	}

	@PostMapping("/api/owners/{ownerId}/pets")
	@PreAuthorize("hasRole('ADMIN')")
	@ResponseStatus(HttpStatus.CREATED)
	public PetResponse create(@PathVariable Long ownerId, @Valid @RequestBody PetRequest request) {
		return PetResponse.from(petService.create(ownerId, request));
	}

	@GetMapping("/api/pets/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public PetResponse get(@PathVariable Long id) {
		return PetResponse.from(petService.get(id));
	}

	@GetMapping("/api/pets")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<PetResponse> list(@RequestParam(required = false) Long ownerId,
			@PageableDefault(size = 20, sort = "id") Pageable pageable) {
		return petService.list(ownerId, pageable).map(PetResponse::from);
	}

	@GetMapping("/api/owners/{ownerId}/pets")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<PetResponse> listByOwner(@PathVariable Long ownerId,
			@PageableDefault(size = 20, sort = "id") Pageable pageable) {
		return petService.listByOwner(ownerId, pageable).map(PetResponse::from);
	}

	@PutMapping("/api/pets/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public PetResponse update(@PathVariable Long id, @Valid @RequestBody PetRequest request) {
		return PetResponse.from(petService.update(id, request));
	}

	@DeleteMapping("/api/pets/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public PetResponse delete(@PathVariable Long id) {
		return PetResponse.from(petService.softDelete(id));
	}
}
