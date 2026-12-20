package com.tomas.vetclinic.owner;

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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/owners")
public class OwnerController {

	private final OwnerService ownerService;

	public OwnerController(OwnerService ownerService) {
		this.ownerService = ownerService;
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<OwnerResponse> create(@Valid @RequestBody OwnerRequest request) {
		OwnerResponse created = ownerService.create(request);
		return ResponseEntity.created(URI.create("/api/owners/" + created.id())).body(created);
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public OwnerResponse get(@PathVariable Long id) {
		return ownerService.get(id);
	}

	@GetMapping
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<OwnerResponse> list(Pageable pageable) {
		return ownerService.list(pageable);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public OwnerResponse update(@PathVariable Long id, @Valid @RequestBody OwnerRequest request) {
		return ownerService.update(id, request);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Void> delete(@PathVariable Long id) {
		ownerService.softDelete(id);
		return ResponseEntity.noContent().build();
	}
}
