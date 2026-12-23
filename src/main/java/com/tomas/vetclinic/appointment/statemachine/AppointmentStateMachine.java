package com.tomas.vetclinic.appointment.statemachine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

import com.tomas.vetclinic.appointment.AppointmentStatus;
import com.tomas.vetclinic.employee.EmployeeRole;

import org.springframework.stereotype.Component;

import static com.tomas.vetclinic.appointment.AppointmentStatus.BOOKED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CANCELLED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CHECKED_IN;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CLOSED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.IN_PROGRESS;
import static com.tomas.vetclinic.appointment.AppointmentStatus.ON_HOLD;
import static com.tomas.vetclinic.appointment.AppointmentStatus.PAID;
import static com.tomas.vetclinic.appointment.AppointmentStatus.READY;

/**
 * The single place that decides which appointment status changes are allowed. It has no repositories and no web
 * types: callers describe the situation in a {@link TransitionContext} and get back the accepted
 * {@link Transition} or an {@link InvalidTransitionException}.
 *
 * <p>
 * Every edge is declared as data in {@link #EDGES}. Any pair of statuses that is not listed is rejected, which
 * includes self-transitions and every move out of the terminal statuses CLOSED and CANCELLED.
 *
 * <table>
 * <caption>Edges</caption>
 * <tr><th>From</th><th>To</th><th>Kind</th><th>Who</th><th>Guard</th></tr>
 * <tr><td>BOOKED</td><td>CHECKED_IN</td><td>FORWARD</td><td>ADMIN</td><td>pet and owner not deleted</td></tr>
 * <tr><td>CHECKED_IN</td><td>IN_PROGRESS</td><td>FORWARD</td><td>assigned VET</td><td>-</td></tr>
 * <tr><td>IN_PROGRESS</td><td>ON_HOLD</td><td>FORWARD</td><td>assigned VET</td><td>reason</td></tr>
 * <tr><td>ON_HOLD</td><td>IN_PROGRESS</td><td>FORWARD</td><td>assigned VET</td><td>-</td></tr>
 * <tr><td>IN_PROGRESS</td><td>READY</td><td>FORWARD</td><td>assigned VET</td><td>non-blank diagnosis</td></tr>
 * <tr><td>READY</td><td>PAID</td><td>FORWARD</td><td>ADMIN</td><td>balance equals zero</td></tr>
 * <tr><td>PAID</td><td>CLOSED</td><td>FORWARD</td><td>ADMIN</td><td>-</td></tr>
 * <tr><td>BOOKED</td><td>CANCELLED</td><td>CANCEL</td><td>ADMIN</td><td>reason</td></tr>
 * <tr><td>CHECKED_IN</td><td>CANCELLED</td><td>CANCEL</td><td>ADMIN</td><td>reason</td></tr>
 * <tr><td>CHECKED_IN</td><td>BOOKED</td><td>ROLLBACK</td><td>ADMIN</td><td>reason</td></tr>
 * <tr><td>IN_PROGRESS</td><td>CHECKED_IN</td><td>ROLLBACK</td><td>ADMIN</td><td>reason</td></tr>
 * <tr><td>ON_HOLD</td><td>IN_PROGRESS</td><td>ROLLBACK</td><td>ADMIN</td><td>reason</td></tr>
 * <tr><td>READY</td><td>IN_PROGRESS</td><td>ROLLBACK</td><td>ADMIN</td><td>reason</td></tr>
 * <tr><td>PAID</td><td>READY</td><td>ROLLBACK</td><td>ADMIN</td><td>reason</td></tr>
 * </table>
 *
 * <p>
 * Rollbacks move one step back along the reverse of an edge. CLOSED to PAID and any move out of CANCELLED are not
 * allowed. ON_HOLD to IN_PROGRESS is a normal forward edge for the assigned VET and a rollback (reason required)
 * for an ADMIN.
 */
@Component
public class AppointmentStateMachine {

	/** Who may take an edge. */
	private enum Actor {
		ADMIN {
			@Override
			boolean permits(TransitionContext ctx) {
				return ctx.actorRole() == EmployeeRole.ADMIN;
			}
		},
		ASSIGNED_VET {
			@Override
			boolean permits(TransitionContext ctx) {
				return ctx.actorRole() == EmployeeRole.VET && ctx.actorEmployeeId() != null
						&& ctx.actorEmployeeId().equals(ctx.assignedVetId());
			}
		};

		abstract boolean permits(TransitionContext ctx);
	}

	/** A condition on the context that must hold for an edge to be taken. */
	private enum Guard {
		PET_ACTIVE("The pet is deleted", TransitionContext::petActive),
		OWNER_ACTIVE("The owner of the pet is deleted", TransitionContext::ownerActive),
		REASON_PROVIDED("A reason is required", ctx -> hasText(ctx.reason())),
		DIAGNOSIS_PROVIDED("A diagnosis is required", ctx -> hasText(ctx.diagnosis())),
		ZERO_BALANCE("The balance must be exactly zero",
				ctx -> ctx.balance() != null && ctx.balance().compareTo(BigDecimal.ZERO) == 0);

		private final String failureMessage;
		private final Predicate<TransitionContext> condition;

		Guard(String failureMessage, Predicate<TransitionContext> condition) {
			this.failureMessage = failureMessage;
			this.condition = condition;
		}

		boolean holds(TransitionContext ctx) {
			return condition.test(ctx);
		}

		String failureMessage() {
			return failureMessage;
		}
	}

	private record Edge(AppointmentStatus from, AppointmentStatus to, TransitionKind kind, Actor actor,
			List<Guard> guards) {

		static Edge of(AppointmentStatus from, AppointmentStatus to, TransitionKind kind, Actor actor,
				Guard... guards) {
			return new Edge(from, to, kind, actor, List.of(guards));
		}
	}

	private static final List<Edge> EDGE_LIST = List.of(
			Edge.of(BOOKED, CHECKED_IN, TransitionKind.FORWARD, Actor.ADMIN, Guard.PET_ACTIVE, Guard.OWNER_ACTIVE),
			Edge.of(CHECKED_IN, IN_PROGRESS, TransitionKind.FORWARD, Actor.ASSIGNED_VET),
			Edge.of(IN_PROGRESS, ON_HOLD, TransitionKind.FORWARD, Actor.ASSIGNED_VET, Guard.REASON_PROVIDED),
			Edge.of(ON_HOLD, IN_PROGRESS, TransitionKind.FORWARD, Actor.ASSIGNED_VET),
			Edge.of(IN_PROGRESS, READY, TransitionKind.FORWARD, Actor.ASSIGNED_VET, Guard.DIAGNOSIS_PROVIDED),
			Edge.of(READY, PAID, TransitionKind.FORWARD, Actor.ADMIN, Guard.ZERO_BALANCE),
			Edge.of(PAID, CLOSED, TransitionKind.FORWARD, Actor.ADMIN),
			Edge.of(BOOKED, CANCELLED, TransitionKind.CANCEL, Actor.ADMIN, Guard.REASON_PROVIDED),
			Edge.of(CHECKED_IN, CANCELLED, TransitionKind.CANCEL, Actor.ADMIN, Guard.REASON_PROVIDED),
			Edge.of(CHECKED_IN, BOOKED, TransitionKind.ROLLBACK, Actor.ADMIN, Guard.REASON_PROVIDED),
			Edge.of(IN_PROGRESS, CHECKED_IN, TransitionKind.ROLLBACK, Actor.ADMIN, Guard.REASON_PROVIDED),
			Edge.of(ON_HOLD, IN_PROGRESS, TransitionKind.ROLLBACK, Actor.ADMIN, Guard.REASON_PROVIDED),
			Edge.of(READY, IN_PROGRESS, TransitionKind.ROLLBACK, Actor.ADMIN, Guard.REASON_PROVIDED),
			Edge.of(PAID, READY, TransitionKind.ROLLBACK, Actor.ADMIN, Guard.REASON_PROVIDED));

	private static final Map<AppointmentStatus, List<Edge>> EDGES = indexByOrigin(EDGE_LIST);

	/** The statuses without any outgoing edge (CLOSED and CANCELLED). */
	private static final Set<AppointmentStatus> TERMINAL = terminalStatusesOf(EDGES);

	private static final Set<AppointmentStatus> EDITABLE = EnumSet.of(CHECKED_IN, IN_PROGRESS, ON_HOLD);

	private static final Set<AppointmentStatus> PAYABLE = EnumSet.of(READY);

	/**
	 * Decides a status change.
	 *
	 * @return the accepted transition
	 * @throws InvalidTransitionException when the pair of statuses has no edge, the actor may not take it, or a guard
	 * fails
	 */
	public Transition decide(AppointmentStatus current, AppointmentStatus target, TransitionContext ctx) {
		Objects.requireNonNull(current, "current");
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(ctx, "ctx");

		List<Edge> candidates = EDGES.getOrDefault(current, List.of()).stream().filter(e -> e.to() == target).toList();
		if (candidates.isEmpty()) {
			throw new InvalidTransitionException("Transition from " + current + " to " + target + " is not allowed");
		}
		List<Edge> permitted = candidates.stream().filter(e -> e.actor().permits(ctx)).toList();
		if (permitted.isEmpty()) {
			throw new InvalidTransitionException(
					"The current user is not allowed to move an appointment from " + current + " to " + target);
		}
		Edge edge = permitted.get(0);
		for (Guard guard : edge.guards()) {
			if (!guard.holds(ctx)) {
				throw new InvalidTransitionException(
						"Cannot move from " + current + " to " + target + ": " + guard.failureMessage());
			}
		}
		return new Transition(edge.from(), edge.to(), edge.kind());
	}

	/** Line items, prescriptions and clinical notes can be changed only in these statuses (rule 5). */
	public boolean isEditable(AppointmentStatus status) {
		return EDITABLE.contains(status);
	}

	/** Payments are accepted only in these statuses (Assumption 11). */
	public boolean canAcceptPayments(AppointmentStatus status) {
		return PAYABLE.contains(status);
	}

	/** The statuses an appointment can never leave: it is finished (closed or cancelled). */
	public Set<AppointmentStatus> terminalStatuses() {
		return TERMINAL;
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	private static Map<AppointmentStatus, List<Edge>> indexByOrigin(List<Edge> edges) {
		Map<AppointmentStatus, List<Edge>> byOrigin = new EnumMap<>(AppointmentStatus.class);
		for (Edge edge : edges) {
			byOrigin.computeIfAbsent(edge.from(), k -> new ArrayList<>()).add(edge);
		}
		return byOrigin;
	}

	private static Set<AppointmentStatus> terminalStatusesOf(Map<AppointmentStatus, List<Edge>> edgesByOrigin) {
		Set<AppointmentStatus> terminal = EnumSet.allOf(AppointmentStatus.class);
		terminal.removeAll(edgesByOrigin.keySet());
		return Collections.unmodifiableSet(terminal);
	}
}
