package com.tomas.vetclinic.appointment;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Line items and prescriptions of an appointment. Only the assigned vet may use these endpoints (an ADMIN gets 403).
 * Every endpoint answers with the updated appointment, including its total and balance.
 */
@RestController
@RequestMapping("/api/appointments/{id}")
@PreAuthorize("hasRole('VET')")
public class AppointmentItemController {

	private final AppointmentItemService itemService;

	public AppointmentItemController(AppointmentItemService itemService) {
		this.itemService = itemService;
	}

	@PostMapping("/line-items")
	public ResponseEntity<AppointmentResponse> addLineItem(@PathVariable Long id,
			@Valid @RequestBody LineItemRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(itemService.addLineItem(id, request));
	}

	@DeleteMapping("/line-items/{itemId}")
	public AppointmentResponse removeLineItem(@PathVariable Long id, @PathVariable Long itemId) {
		return itemService.removeLineItem(id, itemId);
	}

	@PostMapping("/prescriptions")
	public ResponseEntity<AppointmentResponse> addPrescription(@PathVariable Long id,
			@Valid @RequestBody PrescriptionRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(itemService.addPrescription(id, request));
	}

	@DeleteMapping("/prescriptions/{prescriptionId}")
	public AppointmentResponse removePrescription(@PathVariable Long id, @PathVariable Long prescriptionId) {
		return itemService.removePrescription(id, prescriptionId);
	}
}
