package com.tomas.vetclinic.appointment;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PetHistoryController {

	private final PetHistoryService petHistoryService;

	public PetHistoryController(PetHistoryService petHistoryService) {
		this.petHistoryService = petHistoryService;
	}

	@GetMapping("/api/pets/{petId}/history")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<AppointmentResponse> history(@PathVariable Long petId, Pageable pageable) {
		return petHistoryService.history(petId, pageable);
	}
}
