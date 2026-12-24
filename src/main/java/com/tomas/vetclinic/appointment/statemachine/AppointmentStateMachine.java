package com.tomas.vetclinic.appointment.statemachine;

import static com.tomas.vetclinic.appointment.AppointmentStatus.BOOKED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CANCELLED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CHECKED_IN;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CLOSED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.IN_PROGRESS;
import static com.tomas.vetclinic.appointment.AppointmentStatus.ON_HOLD;
import static com.tomas.vetclinic.appointment.AppointmentStatus.PAID;
import static com.tomas.vetclinic.appointment.AppointmentStatus.READY;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import com.tomas.vetclinic.appointment.AppointmentStatus;
import com.tomas.vetclinic.employee.Role;

import org.springframework.stereotype.Component;

/**
 * The single authority on the appointment lifecycle (TASK.md section 4 and Assumption 10). Every other class asks it
 * and never compares statuses itself.
 *
 * <p>
 * It has no repositories and no web types: the caller describes the situation in a {@link TransitionContext}. Each
 * allowed move is an {@link Edge} in {@link #EDGES}. A transition not listed is rejected, so a terminal status (no
 * outgoing edge) and a self-transition are rejected without any special code.
 *
 * <p>
 * Edges. A VET role means "the assigned vet only".
 *
 * <table>
 * <caption>Allowed transitions</caption>
 * <tr>
 * <th>From</th>
 * <th>To</th>
 * <th>Kind</th>
 * <th>Role</th>
 * <th>Guards</th>
 * </tr>
 * <tr>
 * <td>BOOKED</td>
 * <td>CHECKED_IN</td>
 * <td>FORWARD</td>
 * <td>ADMIN</td>
 * <td>pet not deleted, owner not deleted</td>
 * </tr>
 * <tr>
 * <td>CHECKED_IN</td>
 * <td>IN_PROGRESS</td>
 * <td>FORWARD</td>
 * <td>VET</td>
 * <td>none</td>
 * </tr>
 * <tr>
 * <td>IN_PROGRESS</td>
 * <td>ON_HOLD</td>
 * <td>FORWARD</td>
 * <td>VET</td>
 * <td>reason</td>
 * </tr>
 * <tr>
 * <td>ON_HOLD</td>
 * <td>IN_PROGRESS</td>
 * <td>FORWARD</td>
 * <td>VET</td>
 * <td>none</td>
 * </tr>
 * <tr>
 * <td>IN_PROGRESS</td>
 * <td>READY</td>
 * <td>FORWARD</td>
 * <td>VET</td>
 * <td>non-blank diagnosis</td>
 * </tr>
 * <tr>
 * <td>READY</td>
 * <td>PAID</td>
 * <td>FORWARD</td>
 * <td>ADMIN</td>
 * <td>balance compares equal to zero</td>
 * </tr>
 * <tr>
 * <td>PAID</td>
 * <td>CLOSED</td>
 * <td>FORWARD</td>
 * <td>ADMIN</td>
 * <td>none</td>
 * </tr>
 * <tr>
 * <td>BOOKED</td>
 * <td>CANCELLED</td>
 * <td>CANCEL</td>
 * <td>ADMIN</td>
 * <td>reason</td>
 * </tr>
 * <tr>
 * <td>CHECKED_IN</td>
 * <td>CANCELLED</td>
 * <td>CANCEL</td>
 * <td>ADMIN</td>
 * <td>reason</td>
 * </tr>
 * <tr>
 * <td>CHECKED_IN</td>
 * <td>BOOKED</td>
 * <td>ROLLBACK</td>
 * <td>ADMIN</td>
 * <td>reason</td>
 * </tr>
 * <tr>
 * <td>IN_PROGRESS</td>
 * <td>CHECKED_IN</td>
 * <td>ROLLBACK</td>
 * <td>ADMIN</td>
 * <td>reason</td>
 * </tr>
 * <tr>
 * <td>ON_HOLD</td>
 * <td>IN_PROGRESS</td>
 * <td>ROLLBACK</td>
 * <td>ADMIN</td>
 * <td>reason (the assigned vet uses the FORWARD edge above instead)</td>
 * </tr>
 * <tr>
 * <td>READY</td>
 * <td>IN_PROGRESS</td>
 * <td>ROLLBACK</td>
 * <td>ADMIN</td>
 * <td>reason</td>
 * </tr>
 * <tr>
 * <td>PAID</td>
 * <td>READY</td>
 * <td>ROLLBACK</td>
 * <td>ADMIN</td>
 * <td>reason</td>
 * </tr>
 * </table>
 *
 * <p>
 * Rollback rules (Assumption 10): a rollback goes one step back along the reverse of a lifecycle edge, is ADMIN only
 * and needs a reason. CLOSED to PAID and any move out of CANCELLED do not exist because CLOSED and CANCELLED are
 * terminal. Payments and line items are not touched by a rollback.
 *
 * <p>
 * Besides transitions, it answers the status questions of the business rules: {@link #isEditable} (rule 5),
 * {@link #canAcceptPayments} (Assumption 11), {@link #isTerminal} and {@link #openStatuses()} (rule 9).
 */
@Component
public class AppointmentStateMachine {

	private static final List<Edge> EDGES = List.of(
			forward(BOOKED, CHECKED_IN, Role.ADMIN, Guard.PET_ACTIVE, Guard.OWNER_ACTIVE),
			forward(CHECKED_IN, IN_PROGRESS, Role.VET),
			forward(IN_PROGRESS, ON_HOLD, Role.VET, Guard.REASON_PROVIDED),
			forward(ON_HOLD, IN_PROGRESS, Role.VET),
			forward(IN_PROGRESS, READY, Role.VET, Guard.DIAGNOSIS_PROVIDED),
			forward(READY, PAID, Role.ADMIN, Guard.ZERO_BALANCE),
			forward(PAID, CLOSED, Role.ADMIN),
			cancel(BOOKED), cancel(CHECKED_IN),
			rollback(CHECKED_IN, BOOKED), rollback(IN_PROGRESS, CHECKED_IN), rollback(ON_HOLD, IN_PROGRESS),
			rollback(READY, IN_PROGRESS), rollback(PAID, READY));

	private static final Map<AppointmentStatus, Map<AppointmentStatus, List<Edge>>> EDGES_BY_STATUS = index(EDGES);

	private static final Set<AppointmentStatus> EDITABLE = Collections
			.unmodifiableSet(EnumSet.of(CHECKED_IN, IN_PROGRESS, ON_HOLD));

	private static final Set<AppointmentStatus> OPEN = Collections.unmodifiableSet(openStatusesFrom(EDGES_BY_STATUS));

	/** All allowed edges, for documentation and tests. */
	public List<Edge> edges() {
		return EDGES;
	}

	/**
	 * Judges a requested status change.
	 *
	 * @return the accepted transition
	 * @throws InvalidTransitionException (409) when the edge does not exist, the actor may not use it, or a guard fails
	 */
	public Transition decide(AppointmentStatus current, AppointmentStatus target, TransitionContext ctx) {
		Objects.requireNonNull(current, "current");
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(ctx, "ctx");

		List<Edge> candidates = EDGES_BY_STATUS.get(current).get(target);
		if (candidates.isEmpty()) {
			String rule = isTerminal(current) ? current + " is a terminal status" : "the transition is not allowed";
			throw new InvalidTransitionException(current, target, rule);
		}
		Edge edge = candidates.stream()
				.filter(candidate -> candidate.role() == ctx.actorRole())
				.findFirst()
				.orElseThrow(() -> new InvalidTransitionException(current, target, "role " + ctx.actorRole()
						+ " is not allowed, required: " + candidates.stream()
								.map(candidate -> candidate.role().name())
								.collect(Collectors.joining(" or "))));
		if (edge.requiresAssignedVet() && !isAssignedVet(ctx)) {
			throw new InvalidTransitionException(current, target, "only the assigned veterinarian can do this");
		}
		for (Guard guard : Guard.values()) {
			if (edge.guards().contains(guard) && !guard.isSatisfiedBy(ctx)) {
				throw new InvalidTransitionException(current, target, guard.description());
			}
		}
		return new Transition(edge.kind(), edge);
	}

	/** True while line items, prescriptions and clinical notes may be changed (rule 5). */
	public boolean isEditable(AppointmentStatus status) {
		return EDITABLE.contains(status);
	}

	/** True while payments may be registered (Assumption 11). */
	public boolean canAcceptPayments(AppointmentStatus status) {
		return status == READY;
	}

	/** True for a status with no outgoing edge. */
	public boolean isTerminal(AppointmentStatus status) {
		return EDGES_BY_STATUS.get(status).values().stream().allMatch(List::isEmpty);
	}

	/** The non-terminal statuses, i.e. the appointments that are still open (rule 9). */
	public Set<AppointmentStatus> openStatuses() {
		return OPEN;
	}

	private static boolean isAssignedVet(TransitionContext ctx) {
		return ctx.actorEmployeeId() != null && ctx.actorEmployeeId().equals(ctx.assignedVetId());
	}

	private static Edge forward(AppointmentStatus from, AppointmentStatus to, Role role, Guard... guards) {
		return new Edge(from, to, TransitionKind.FORWARD, role, Set.of(guards));
	}

	private static Edge cancel(AppointmentStatus from) {
		return new Edge(from, CANCELLED, TransitionKind.CANCEL, Role.ADMIN, Set.of(Guard.REASON_PROVIDED));
	}

	private static Edge rollback(AppointmentStatus from, AppointmentStatus to) {
		return new Edge(from, to, TransitionKind.ROLLBACK, Role.ADMIN, Set.of(Guard.REASON_PROVIDED));
	}

	private static Map<AppointmentStatus, Map<AppointmentStatus, List<Edge>>> index(List<Edge> edges) {
		Map<AppointmentStatus, Map<AppointmentStatus, List<Edge>>> byFrom = new EnumMap<>(AppointmentStatus.class);
		for (AppointmentStatus from : AppointmentStatus.values()) {
			Map<AppointmentStatus, List<Edge>> byTo = new EnumMap<>(AppointmentStatus.class);
			for (AppointmentStatus to : AppointmentStatus.values()) {
				byTo.put(to, new ArrayList<>());
			}
			byFrom.put(from, byTo);
		}
		for (Edge edge : edges) {
			byFrom.get(edge.from()).get(edge.to()).add(edge);
		}
		return byFrom;
	}

	private static Set<AppointmentStatus> openStatusesFrom(
			Map<AppointmentStatus, Map<AppointmentStatus, List<Edge>>> byFrom) {
		Set<AppointmentStatus> open = EnumSet.noneOf(AppointmentStatus.class);
		byFrom.forEach((from, byTo) -> {
			if (byTo.values().stream().anyMatch(edges -> !edges.isEmpty())) {
				open.add(from);
			}
		});
		return open;
	}
}
