package com.tomas.vetclinic.appointment;

import java.time.LocalDateTime;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.common.BadRequestException;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.employee.EmployeeRepository;
import com.tomas.vetclinic.employee.EmployeeRole;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppointmentService {

	private final AppointmentRepository appointmentRepository;
	private final PetRepository petRepository;
	private final EmployeeRepository employeeRepository;
	private final CurrentUser currentUser;
	private final AppointmentStateMachine stateMachine;

	public AppointmentService(AppointmentRepository appointmentRepository, PetRepository petRepository,
			EmployeeRepository employeeRepository, CurrentUser currentUser, AppointmentStateMachine stateMachine) {
		this.appointmentRepository = appointmentRepository;
		this.petRepository = petRepository;
		this.employeeRepository = employeeRepository;
		this.currentUser = currentUser;
		this.stateMachine = stateMachine;
	}

	@Transactional
	public AppointmentResponse create(AppointmentRequest request) {
		Pet pet = petRepository.findById(request.petId())
				.orElseThrow(() -> new NotFoundException("Pet " + request.petId() + " not found"));
		if (pet.isDeleted() || pet.getOwner().isDeleted()) {
			throw new ConflictException("Pet " + pet.getId() + " or its owner was deleted and cannot get appointments");
		}
		Employee vet = employeeRepository.findById(request.vetId())
				.orElseThrow(() -> new NotFoundException("Vet " + request.vetId() + " not found"));
		if (vet.getRole() != EmployeeRole.VET || !vet.isActive()) {
			throw new BadRequestException("Employee " + vet.getId() + " is not an active vet");
		}
		Employee admin = employeeRepository.findById(currentUser.id())
				.orElseThrow(() -> new NotFoundException("Employee " + currentUser.id() + " not found"));
		Appointment appointment = new Appointment(pet, vet, admin, request.dateTime(), request.complaint().trim());
		appointmentRepository.save(appointment);
		return AppointmentResponse.from(appointment);
	}

	@Transactional(readOnly = true)
	public AppointmentResponse get(Long id) {
		Appointment appointment = findDetailed(id);
		checkCanRead(appointment);
		return AppointmentResponse.from(appointment);
	}

	@Transactional(readOnly = true)
	public Page<AppointmentResponse> list(LocalDateTime from, LocalDateTime to, Long vetId, Long petId,
			AppointmentStatus status, Pageable pageable) {
		Long effectiveVetId = vetId;
		if (currentUser.role() == EmployeeRole.VET) {
			Long own = currentUser.id();
			if (vetId != null && !vetId.equals(own)) {
				return Page.empty(pageable);
			}
			effectiveVetId = own;
		}
		return appointmentRepository.search(from, to, effectiveVetId, petId, status, pageable)
				.map(AppointmentResponse::from);
	}

	@Transactional
	public AppointmentResponse updateClinicalNotes(Long id, ClinicalNotesRequest request) {
		Appointment appointment = findDetailed(id);
		if (!appointment.getVet().getId().equals(currentUser.id())) {
			throw new AccessDeniedException("Only the assigned vet can edit the clinical notes");
		}
		if (!stateMachine.isEditable(appointment.getStatus())) {
			throw new ConflictException(
					"Clinical notes cannot be edited while the appointment is " + appointment.getStatus());
		}
		appointment.updateClinicalNotes(request.anamnesis(), request.diagnosis(), request.examinationNotes());
		appointmentRepository.flush();
		return AppointmentResponse.from(appointment);
	}

	private Appointment findDetailed(Long id) {
		return appointmentRepository.findDetailedById(id)
				.orElseThrow(() -> new NotFoundException("Appointment " + id + " not found"));
	}

	private void checkCanRead(Appointment appointment) {
		if (currentUser.role() == EmployeeRole.VET && !appointment.getVet().getId().equals(currentUser.id())) {
			throw new AccessDeniedException("Appointment belongs to another vet");
		}
	}
}
