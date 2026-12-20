package com.tomas.vetclinic.appointment;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payments of an appointment. Only an ADMIN registers them. An ADMIN or the assigned vet can list them.
 */
@RestController
@RequestMapping("/api/appointments/{id}/payments")
public class AppointmentPaymentController {

	private final AppointmentPaymentService paymentService;

	public AppointmentPaymentController(AppointmentPaymentService paymentService) {
		this.paymentService = paymentService;
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<AppointmentResponse> register(@PathVariable Long id,
			@Valid @RequestBody PaymentRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.register(id, request));
	}

	@GetMapping
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public List<PaymentResponse> list(@PathVariable Long id) {
		return paymentService.list(id);
	}
}
