package com.tomas.vetclinic.owner;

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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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
	@ResponseStatus(HttpStatus.CREATED)
	public OwnerResponse create(@Valid @RequestBody OwnerRequest request) {
		return OwnerResponse.from(ownerService.create(request));
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public OwnerResponse get(@PathVariable Long id) {
		return OwnerResponse.from(ownerService.get(id));
	}

	@GetMapping
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<OwnerResponse> list(@PageableDefault(size = 20, sort = "id") Pageable pageable) {
		return ownerService.list(pageable).map(OwnerResponse::from);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public OwnerResponse update(@PathVariable Long id, @Valid @RequestBody OwnerRequest request) {
		return OwnerResponse.from(ownerService.update(id, request));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public OwnerResponse delete(@PathVariable Long id) {
		return OwnerResponse.from(ownerService.softDelete(id));
	}
}
