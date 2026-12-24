package com.tomas.vetclinic.appointment;

import com.tomas.vetclinic.appointment.statemachine.AppointmentStateMachine;
import com.tomas.vetclinic.common.OpenAppointmentChecker;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implements the owner deletion guard of rule 9. The statuses that count as open come only from the state machine and
 * are handed to the query as a parameter, so no status is named here.
 */
@Component
class OwnerOpenAppointmentChecker implements OpenAppointmentChecker {

	private final AppointmentRepository appointmentRepository;

	private final AppointmentStateMachine stateMachine;

	OwnerOpenAppointmentChecker(AppointmentRepository appointmentRepository, AppointmentStateMachine stateMachine) {
		this.appointmentRepository = appointmentRepository;
		this.stateMachine = stateMachine;
	}

	@Override
	@Transactional(readOnly = true)
	public boolean ownerHasOpenAppointments(Long ownerId) {
		return appointmentRepository.existsByOwnerIdAndStatusIn(ownerId, stateMachine.openStatuses());
	}
}
