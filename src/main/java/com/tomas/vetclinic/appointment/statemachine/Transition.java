package com.tomas.vetclinic.appointment.statemachine;

/**
 * An accepted transition.
 *
 * @param kind FORWARD, CANCEL or ROLLBACK
 * @param edge the edge that was applied
 */
public record Transition(TransitionKind kind, Edge edge) {
}
