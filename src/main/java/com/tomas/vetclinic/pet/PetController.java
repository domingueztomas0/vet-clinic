package com.tomas.vetclinic.pet;

import java.net.URI;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PetController {

	private final PetService petService;

	public PetController(PetService petService) {
		this.petService = petService;
	}

	@PostMapping("/api/owners/{ownerId}/pets")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<PetResponse> create(@PathVariable Long ownerId, @Valid @RequestBody PetRequest request) {
		PetResponse created = petService.create(ownerId, request);
		return ResponseEntity.created(URI.create("/api/pets/" + created.id())).body(created);
	}

	@GetMapping("/api/owners/{ownerId}/pets")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<PetResponse> listByOwner(@PathVariable Long ownerId, Pageable pageable) {
		return petService.listByOwner(ownerId, pageable);
	}

	@GetMapping("/api/pets/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public PetResponse get(@PathVariable Long id) {
		return petService.get(id);
	}

	@GetMapping("/api/pets")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<PetResponse> list(@RequestParam(required = false) Long ownerId, Pageable pageable) {
		return petService.list(ownerId, pageable);
	}

	@PutMapping("/api/pets/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public PetResponse update(@PathVariable Long id, @Valid @RequestBody PetRequest request) {
		return petService.update(id, request);
	}

	@DeleteMapping("/api/pets/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Void> delete(@PathVariable Long id) {
		petService.softDelete(id);
		return ResponseEntity.noContent().build();
	}
}
