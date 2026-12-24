package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AppointmentController {

	private final AppointmentService appointmentService;

	private final AppointmentItemService itemService;

	private final AppointmentPaymentService paymentService;

	public AppointmentController(AppointmentService appointmentService, AppointmentItemService itemService,
			AppointmentPaymentService paymentService) {
		this.appointmentService = appointmentService;
		this.itemService = itemService;
		this.paymentService = paymentService;
	}

	@PostMapping("/api/appointments")
	@PreAuthorize("hasRole('ADMIN')")
	@ResponseStatus(HttpStatus.CREATED)
	public AppointmentResponse create(@Valid @RequestBody CreateAppointmentRequest request) {
		return appointmentService.create(request);
	}

	@GetMapping("/api/appointments/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public AppointmentResponse get(@PathVariable Long id) {
		return appointmentService.get(id);
	}

	@GetMapping("/api/appointments")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<AppointmentResponse> list(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
			@RequestParam(required = false) Long vetId, @RequestParam(required = false) Long petId,
			@RequestParam(required = false) AppointmentStatus status,
			@PageableDefault(size = 20) @SortDefault.SortDefaults({
					@SortDefault(sort = "dateTime", direction = Sort.Direction.DESC),
					@SortDefault(sort = "id", direction = Sort.Direction.ASC) }) Pageable pageable) {
		return appointmentService.list(from, to, vetId, petId, status, pageable);
	}

	@GetMapping("/api/pets/{petId}/history")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public Page<AppointmentResponse> history(@PathVariable Long petId,
			@PageableDefault(size = 20) @SortDefault.SortDefaults({
					@SortDefault(sort = "dateTime", direction = Sort.Direction.DESC),
					@SortDefault(sort = "id", direction = Sort.Direction.DESC) }) Pageable pageable) {
		return appointmentService.history(petId, pageable);
	}

	@PostMapping("/api/appointments/{id}/transitions")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public AppointmentResponse transition(@PathVariable Long id, @Valid @RequestBody TransitionRequest request) {
		return appointmentService.transition(id, request);
	}

	@PatchMapping("/api/appointments/{id}/clinical-notes")
	@PreAuthorize("hasRole('VET')")
	public AppointmentResponse updateClinicalNotes(@PathVariable Long id,
			@Valid @RequestBody ClinicalNotesRequest request) {
		return appointmentService.updateClinicalNotes(id, request);
	}

	@PostMapping("/api/appointments/{id}/line-items")
	@PreAuthorize("hasRole('VET')")
	@ResponseStatus(HttpStatus.CREATED)
	public AppointmentResponse addLineItem(@PathVariable Long id, @Valid @RequestBody LineItemRequest request) {
		return itemService.addLineItem(id, request);
	}

	@DeleteMapping("/api/appointments/{id}/line-items/{itemId}")
	@PreAuthorize("hasRole('VET')")
	public AppointmentResponse removeLineItem(@PathVariable Long id, @PathVariable Long itemId) {
		return itemService.removeLineItem(id, itemId);
	}

	@PostMapping("/api/appointments/{id}/prescriptions")
	@PreAuthorize("hasRole('VET')")
	@ResponseStatus(HttpStatus.CREATED)
	public AppointmentResponse addPrescription(@PathVariable Long id, @Valid @RequestBody PrescriptionRequest request) {
		return itemService.addPrescription(id, request);
	}

	@PostMapping("/api/appointments/{id}/payments")
	@PreAuthorize("hasRole('ADMIN')")
	@ResponseStatus(HttpStatus.CREATED)
	public AppointmentResponse registerPayment(@PathVariable Long id, @Valid @RequestBody PaymentRequest request) {
		return paymentService.register(id, request);
	}

	@GetMapping("/api/appointments/{id}/payments")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public List<PaymentResponse> listPayments(@PathVariable Long id) {
		return appointmentService.listPayments(id);
	}

	@DeleteMapping("/api/appointments/{id}/prescriptions/{prescriptionId}")
	@PreAuthorize("hasRole('VET')")
	public AppointmentResponse removePrescription(@PathVariable Long id, @PathVariable Long prescriptionId) {
		return itemService.removePrescription(id, prescriptionId);
	}
}
