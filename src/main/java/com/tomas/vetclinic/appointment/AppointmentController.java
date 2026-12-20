package com.tomas.vetclinic.appointment;

import java.net.URI;
import java.time.LocalDateTime;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/appointments")
public class AppointmentController {

	private final AppointmentService appointmentService;

	public AppointmentController(AppointmentService appointmentService) {
		this.appointmentService = appointmentService;
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody AppointmentRequest request) {
		AppointmentResponse created = appointmentService.create(request);
		return ResponseEntity.created(URI.create("/api/appointments/" + created.id())).body(created);
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public AppointmentResponse get(@PathVariable Long id) {
		return appointmentService.get(id);
	}

	@GetMapping
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<AppointmentResponse> list(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
			@RequestParam(required = false) Long vetId,
			@RequestParam(required = false) Long petId,
			@RequestParam(required = false) AppointmentStatus status,
			@PageableDefault(sort = "dateTime", direction = Sort.Direction.DESC) Pageable pageable) {
		return appointmentService.list(from, to, vetId, petId, status, pageable);
	}

	@PostMapping("/{id}/transitions")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public AppointmentResponse transition(@PathVariable Long id, @Valid @RequestBody TransitionRequest request) {
		return appointmentService.transition(id, request);
	}

	@PatchMapping("/{id}/clinical-notes")
	@PreAuthorize("hasRole('VET')")
	public AppointmentResponse updateClinicalNotes(@PathVariable Long id,
			@Valid @RequestBody ClinicalNotesRequest request) {
		return appointmentService.updateClinicalNotes(id, request);
	}
}
