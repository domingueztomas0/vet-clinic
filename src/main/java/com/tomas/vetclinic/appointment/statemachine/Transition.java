package com.tomas.vetclinic.appointment.statemachine;

import com.tomas.vetclinic.appointment.AppointmentStatus;

/**
 * An accepted status change: the edge that was taken and its kind.
 */
public record Transition(AppointmentStatus from, AppointmentStatus to, TransitionKind kind) {
}
