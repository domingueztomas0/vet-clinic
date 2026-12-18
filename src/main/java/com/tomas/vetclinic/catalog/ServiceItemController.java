package com.tomas.vetclinic.catalog;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/services")
public class ServiceItemController {

	private final ServiceItemService service;

	public ServiceItemController(ServiceItemService service) {
		this.service = service;
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<ServiceItemResponse> create(@Valid @RequestBody ServiceItemRequest request) {
		ServiceItemResponse created = service.create(request);
		return ResponseEntity.created(URI.create("/api/services/" + created.id())).body(created);
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public ServiceItemResponse get(@PathVariable Long id) {
		return service.get(id);
	}

	@GetMapping
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<ServiceItemResponse> list(@RequestParam(required = false) String name, Pageable pageable) {
		return service.list(name, pageable);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public ServiceItemResponse update(@PathVariable Long id, @Valid @RequestBody ServiceItemRequest request) {
		return service.update(id, request);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<Void> delete(@PathVariable Long id) {
		service.delete(id);
		return ResponseEntity.noContent().build();
	}
}
