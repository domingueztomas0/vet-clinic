package com.tomas.vetclinic.appointment.statemachine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.tomas.vetclinic.appointment.AppointmentStatus;
import com.tomas.vetclinic.employee.EmployeeRole;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.tomas.vetclinic.appointment.AppointmentStatus.BOOKED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CANCELLED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CHECKED_IN;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CLOSED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.IN_PROGRESS;
import static com.tomas.vetclinic.appointment.AppointmentStatus.ON_HOLD;
import static com.tomas.vetclinic.appointment.AppointmentStatus.PAID;
import static com.tomas.vetclinic.appointment.AppointmentStatus.READY;
import static com.tomas.vetclinic.appointment.statemachine.TransitionKind.CANCEL;
import static com.tomas.vetclinic.appointment.statemachine.TransitionKind.FORWARD;
import static com.tomas.vetclinic.appointment.statemachine.TransitionKind.ROLLBACK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppointmentStateMachineTest {

	private static final Long ASSIGNED_VET_ID = 7L;
	private static final Long OTHER_VET_ID = 8L;
	private static final Long ADMIN_ID = 1L;

	private final AppointmentStateMachine machine = new AppointmentStateMachine();

	private record Edge(AppointmentStatus from, AppointmentStatus to, EmployeeRole role, TransitionKind kind) {
	}

	/** The expected edges, written independently of the implementation. */
	private static final List<Edge> ALLOWED = List.of(
			new Edge(BOOKED, CHECKED_IN, EmployeeRole.ADMIN, FORWARD),
			new Edge(CHECKED_IN, IN_PROGRESS, EmployeeRole.VET, FORWARD),
			new Edge(IN_PROGRESS, ON_HOLD, EmployeeRole.VET, FORWARD),
			new Edge(ON_HOLD, IN_PROGRESS, EmployeeRole.VET, FORWARD),
			new Edge(IN_PROGRESS, READY, EmployeeRole.VET, FORWARD),
			new Edge(READY, PAID, EmployeeRole.ADMIN, FORWARD),
			new Edge(PAID, CLOSED, EmployeeRole.ADMIN, FORWARD),
			new Edge(BOOKED, CANCELLED, EmployeeRole.ADMIN, CANCEL),
			new Edge(CHECKED_IN, CANCELLED, EmployeeRole.ADMIN, CANCEL),
			new Edge(CHECKED_IN, BOOKED, EmployeeRole.ADMIN, ROLLBACK),
			new Edge(IN_PROGRESS, CHECKED_IN, EmployeeRole.ADMIN, ROLLBACK),
			new Edge(ON_HOLD, IN_PROGRESS, EmployeeRole.ADMIN, ROLLBACK),
			new Edge(READY, IN_PROGRESS, EmployeeRole.ADMIN, ROLLBACK),
			new Edge(PAID, READY, EmployeeRole.ADMIN, ROLLBACK));

	private static final List<Edge> ROLLBACKS = ALLOWED.stream().filter(e -> e.kind() == ROLLBACK).toList();

	private static TransitionContext adminCtx() {
		return new TransitionContext(EmployeeRole.ADMIN, ADMIN_ID, ASSIGNED_VET_ID, "a reason", "a diagnosis",
				BigDecimal.ZERO, true, true);
	}

	private static TransitionContext assignedVetCtx() {
		return new TransitionContext(EmployeeRole.VET, ASSIGNED_VET_ID, ASSIGNED_VET_ID, "a reason", "a diagnosis",
				BigDecimal.ZERO, true, true);
	}

	private static TransitionContext otherVetCtx() {
		return new TransitionContext(EmployeeRole.VET, OTHER_VET_ID, ASSIGNED_VET_ID, "a reason", "a diagnosis",
				BigDecimal.ZERO, true, true);
	}

	private static TransitionContext validCtx(EmployeeRole role) {
		return role == EmployeeRole.ADMIN ? adminCtx() : assignedVetCtx();
	}

	private static TransitionContext withReason(TransitionContext c, String reason) {
		return new TransitionContext(c.actorRole(), c.actorEmployeeId(), c.assignedVetId(), reason, c.diagnosis(),
				c.balance(), c.petActive(), c.ownerActive());
	}

	private static TransitionContext withDiagnosis(TransitionContext c, String diagnosis) {
		return new TransitionContext(c.actorRole(), c.actorEmployeeId(), c.assignedVetId(), c.reason(), diagnosis,
				c.balance(), c.petActive(), c.ownerActive());
	}

	private static TransitionContext withBalance(TransitionContext c, BigDecimal balance) {
		return new TransitionContext(c.actorRole(), c.actorEmployeeId(), c.assignedVetId(), c.reason(),
				c.diagnosis(), balance, c.petActive(), c.ownerActive());
	}

	private static TransitionContext withPetAndOwner(TransitionContext c, boolean petActive, boolean ownerActive) {
		return new TransitionContext(c.actorRole(), c.actorEmployeeId(), c.assignedVetId(), c.reason(),
				c.diagnosis(), c.balance(), petActive, ownerActive);
	}

	private static boolean isAllowed(AppointmentStatus from, AppointmentStatus to, EmployeeRole role) {
		return ALLOWED.stream().anyMatch(e -> e.from() == from && e.to() == to && e.role() == role);
	}

	// ---------------------------------------------------------------- all 8 x 8 pairs

	static Stream<Arguments> allStatusPairs() {
		List<Arguments> pairs = new ArrayList<>();
		for (AppointmentStatus from : AppointmentStatus.values()) {
			for (AppointmentStatus to : AppointmentStatus.values()) {
				pairs.add(Arguments.of(from, to));
			}
		}
		return pairs.stream();
	}

	@Test
	void coversSixtyFourStatusPairs() {
		assertThat(allStatusPairs().count()).isEqualTo(64);
	}

	@ParameterizedTest(name = "{0} to {1}")
	@MethodSource("allStatusPairs")
	void acceptsEveryAllowedPairForTheRightRoleAndRejectsEveryOtherCombination(AppointmentStatus from,
			AppointmentStatus to) {
		for (EmployeeRole role : EmployeeRole.values()) {
			TransitionContext ctx = validCtx(role);
			if (isAllowed(from, to, role)) {
				Edge expected = ALLOWED.stream()
						.filter(e -> e.from() == from && e.to() == to && e.role() == role)
						.findFirst()
						.orElseThrow();
				Transition transition = machine.decide(from, to, ctx);
				assertThat(transition).isEqualTo(new Transition(from, to, expected.kind()));
			}
			else {
				assertThatThrownBy(() -> machine.decide(from, to, ctx))
						.as("%s to %s as %s", from, to, role)
						.isInstanceOf(InvalidTransitionException.class);
			}
		}
	}

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void rejectsSelfTransitions(AppointmentStatus status) {
		for (TransitionContext ctx : List.of(adminCtx(), assignedVetCtx())) {
			assertThatThrownBy(() -> machine.decide(status, status, ctx))
					.isInstanceOf(InvalidTransitionException.class);
		}
	}

	// ---------------------------------------------------------------- wrong role and unassigned vet

	static Stream<Edge> forwardAndCancelEdges() {
		return ALLOWED.stream().filter(e -> e.kind() != ROLLBACK);
	}

	@ParameterizedTest
	@MethodSource("forwardAndCancelEdges")
	void rejectsTheWrongRoleOnEveryForwardAndCancelEdge(Edge edge) {
		EmployeeRole wrongRole = edge.role() == EmployeeRole.ADMIN ? EmployeeRole.VET : EmployeeRole.ADMIN;
		TransitionContext ctx = wrongRole == EmployeeRole.ADMIN ? adminCtx() : assignedVetCtx();

		// ON_HOLD to IN_PROGRESS is a rollback for an ADMIN, so the wrong-role case does not apply to it
		if (edge.from() == ON_HOLD && edge.to() == IN_PROGRESS) {
			return;
		}
		assertThatThrownBy(() -> machine.decide(edge.from(), edge.to(), ctx))
				.isInstanceOf(InvalidTransitionException.class);
	}

	static Stream<Edge> vetEdges() {
		return ALLOWED.stream().filter(e -> e.role() == EmployeeRole.VET);
	}

	@ParameterizedTest
	@MethodSource("vetEdges")
	void rejectsAVetWhoIsNotTheAssignedVetOnEveryVetEdge(Edge edge) {
		assertThatThrownBy(() -> machine.decide(edge.from(), edge.to(), otherVetCtx()))
				.isInstanceOf(InvalidTransitionException.class);
	}

	@Test
	void rejectsAVetWhenTheAssignedVetIsUnknown() {
		TransitionContext ctx = new TransitionContext(EmployeeRole.VET, ASSIGNED_VET_ID, null, "r", "d",
				BigDecimal.ZERO, true, true);

		assertThatThrownBy(() -> machine.decide(CHECKED_IN, IN_PROGRESS, ctx))
				.isInstanceOf(InvalidTransitionException.class);
	}

	@Test
	void rejectsACallerWithoutARole() {
		TransitionContext ctx = new TransitionContext(null, null, ASSIGNED_VET_ID, "r", "d", BigDecimal.ZERO, true,
				true);

		assertThatThrownBy(() -> machine.decide(BOOKED, CHECKED_IN, ctx))
				.isInstanceOf(InvalidTransitionException.class);
	}

	// ---------------------------------------------------------------- guards

	@Test
	void rejectsCheckInWhenThePetIsDeleted() {
		TransitionContext ctx = withPetAndOwner(adminCtx(), false, true);

		assertThatThrownBy(() -> machine.decide(BOOKED, CHECKED_IN, ctx))
				.isInstanceOf(InvalidTransitionException.class)
				.hasMessageContaining("pet");
	}

	@Test
	void rejectsCheckInWhenTheOwnerIsDeleted() {
		TransitionContext ctx = withPetAndOwner(adminCtx(), true, false);

		assertThatThrownBy(() -> machine.decide(BOOKED, CHECKED_IN, ctx))
				.isInstanceOf(InvalidTransitionException.class)
				.hasMessageContaining("owner");
	}

	@Test
	void checkInDoesNotNeedAReason() {
		TransitionContext ctx = withReason(adminCtx(), null);

		assertThat(machine.decide(BOOKED, CHECKED_IN, ctx).kind()).isEqualTo(FORWARD);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "\t\n" })
	void rejectsPuttingOnHoldWithoutAReason(String reason) {
		TransitionContext ctx = withReason(assignedVetCtx(), reason);

		assertThatThrownBy(() -> machine.decide(IN_PROGRESS, ON_HOLD, ctx))
				.isInstanceOf(InvalidTransitionException.class)
				.hasMessageContaining("reason");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "\t\n" })
	void rejectsReadyWithAMissingOrBlankDiagnosis(String diagnosis) {
		TransitionContext ctx = withDiagnosis(assignedVetCtx(), diagnosis);

		assertThatThrownBy(() -> machine.decide(IN_PROGRESS, READY, ctx))
				.isInstanceOf(InvalidTransitionException.class)
				.hasMessageContaining("diagnosis");
	}

	@Test
	void resumingFromHoldNeedsNoReasonForTheAssignedVet() {
		TransitionContext ctx = withReason(assignedVetCtx(), null);

		assertThat(machine.decide(ON_HOLD, IN_PROGRESS, ctx)).isEqualTo(new Transition(ON_HOLD, IN_PROGRESS, FORWARD));
	}

	@ParameterizedTest
	@ValueSource(strings = { "0.01", "-0.01", "130.00", "-130.00" })
	void rejectsPaidWhenTheBalanceIsNotZero(String balance) {
		TransitionContext ctx = withBalance(adminCtx(), new BigDecimal(balance));

		assertThatThrownBy(() -> machine.decide(READY, PAID, ctx))
				.isInstanceOf(InvalidTransitionException.class)
				.hasMessageContaining("balance");
	}

	@Test
	void rejectsPaidWhenTheBalanceIsUnknown() {
		TransitionContext ctx = withBalance(adminCtx(), null);

		assertThatThrownBy(() -> machine.decide(READY, PAID, ctx)).isInstanceOf(InvalidTransitionException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "0.0", "0.00", "-0.00" })
	void acceptsPaidWhenTheBalanceComparesEqualToZero(String balance) {
		TransitionContext ctx = withBalance(adminCtx(), new BigDecimal(balance));

		assertThat(machine.decide(READY, PAID, ctx)).isEqualTo(new Transition(READY, PAID, FORWARD));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "  " })
	void rejectsCancellationWithoutAReason(String reason) {
		for (AppointmentStatus from : List.of(BOOKED, CHECKED_IN)) {
			TransitionContext ctx = withReason(adminCtx(), reason);

			assertThatThrownBy(() -> machine.decide(from, CANCELLED, ctx))
					.isInstanceOf(InvalidTransitionException.class)
					.hasMessageContaining("reason");
		}
	}

	@Test
	void cancelsFromBookedAndCheckedInWithAReason() {
		assertThat(machine.decide(BOOKED, CANCELLED, adminCtx())).isEqualTo(new Transition(BOOKED, CANCELLED, CANCEL));
		assertThat(machine.decide(CHECKED_IN, CANCELLED, adminCtx()))
				.isEqualTo(new Transition(CHECKED_IN, CANCELLED, CANCEL));
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "IN_PROGRESS", "ON_HOLD", "READY", "PAID", "CLOSED",
			"CANCELLED" })
	void cannotCancelOnceTheVisitHasStarted(AppointmentStatus from) {
		assertThatThrownBy(() -> machine.decide(from, CANCELLED, adminCtx()))
				.isInstanceOf(InvalidTransitionException.class);
	}

	// ---------------------------------------------------------------- rollbacks

	static Stream<Edge> rollbackEdges() {
		return ROLLBACKS.stream();
	}

	@Test
	void declaresExactlyFiveRollbacks() {
		assertThat(ROLLBACKS).hasSize(5);
	}

	@ParameterizedTest
	@MethodSource("rollbackEdges")
	void rollbackSucceedsForAnAdminWithAReason(Edge edge) {
		Transition transition = machine.decide(edge.from(), edge.to(), adminCtx());

		assertThat(transition).isEqualTo(new Transition(edge.from(), edge.to(), ROLLBACK));
	}

	@ParameterizedTest
	@MethodSource("rollbackEdges")
	void rollbackFailsWithoutAReason(Edge edge) {
		for (String reason : new String[] { null, "", "   " }) {
			TransitionContext ctx = withReason(adminCtx(), reason);

			assertThatThrownBy(() -> machine.decide(edge.from(), edge.to(), ctx))
					.isInstanceOf(InvalidTransitionException.class)
					.hasMessageContaining("reason");
		}
	}

	@ParameterizedTest
	@MethodSource("rollbackEdges")
	void rollbackFailsForAVetExceptOnHoldToInProgressWhichIsTheNormalForwardEdge(Edge edge) {
		boolean isResume = edge.from() == ON_HOLD && edge.to() == IN_PROGRESS;
		for (TransitionContext ctx : List.of(assignedVetCtx(), otherVetCtx())) {
			boolean assigned = ctx.actorEmployeeId().equals(ASSIGNED_VET_ID);
			if (isResume && assigned) {
				assertThat(machine.decide(edge.from(), edge.to(), ctx).kind()).isEqualTo(FORWARD);
			}
			else {
				assertThatThrownBy(() -> machine.decide(edge.from(), edge.to(), ctx))
						.isInstanceOf(InvalidTransitionException.class);
			}
		}
	}

	@Test
	void adminResumingFromHoldIsARollbackThatNeedsAReason() {
		assertThat(machine.decide(ON_HOLD, IN_PROGRESS, adminCtx()).kind()).isEqualTo(ROLLBACK);
		assertThatThrownBy(() -> machine.decide(ON_HOLD, IN_PROGRESS, withReason(adminCtx(), " ")))
				.isInstanceOf(InvalidTransitionException.class);
	}

	@Test
	void vetResumingFromHoldWithAReasonIsStillAForwardMove() {
		assertThat(machine.decide(ON_HOLD, IN_PROGRESS, assignedVetCtx()).kind()).isEqualTo(FORWARD);
	}

	@ParameterizedTest
	@EnumSource(value = AppointmentStatus.class, names = { "CLOSED", "CANCELLED" })
	void terminalStatusesRejectEveryTargetForEveryActor(AppointmentStatus terminal) {
		for (AppointmentStatus target : AppointmentStatus.values()) {
			for (TransitionContext ctx : List.of(adminCtx(), assignedVetCtx(), otherVetCtx())) {
				assertThatThrownBy(() -> machine.decide(terminal, target, ctx))
						.as("%s to %s", terminal, target)
						.isInstanceOf(InvalidTransitionException.class);
			}
		}
	}

	@Test
	void rejectsRollbackFromClosedToPaidAndFromCancelledToBooked() {
		assertThatThrownBy(() -> machine.decide(CLOSED, PAID, adminCtx()))
				.isInstanceOf(InvalidTransitionException.class);
		assertThatThrownBy(() -> machine.decide(CANCELLED, BOOKED, adminCtx()))
				.isInstanceOf(InvalidTransitionException.class);
	}

	@Test
	void rejectsBackwardMovesThatAreNotOneStepRollbacks() {
		assertThatThrownBy(() -> machine.decide(READY, CHECKED_IN, adminCtx()))
				.isInstanceOf(InvalidTransitionException.class);
		assertThatThrownBy(() -> machine.decide(PAID, IN_PROGRESS, adminCtx()))
				.isInstanceOf(InvalidTransitionException.class);
		assertThatThrownBy(() -> machine.decide(IN_PROGRESS, BOOKED, adminCtx()))
				.isInstanceOf(InvalidTransitionException.class);
		assertThatThrownBy(() -> machine.decide(BOOKED, READY, adminCtx()))
				.isInstanceOf(InvalidTransitionException.class);
	}

	@Test
	void rollbackIgnoresTheDeletedFlagsAndTheBalance() {
		TransitionContext ctx = withBalance(withPetAndOwner(adminCtx(), false, false), new BigDecimal("50.00"));

		assertThat(machine.decide(PAID, READY, ctx).kind()).isEqualTo(ROLLBACK);
		assertThat(machine.decide(CHECKED_IN, BOOKED, ctx).kind()).isEqualTo(ROLLBACK);
	}

	// ---------------------------------------------------------------- status predicates

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void isEditableIsTrueOnlyForCheckedInInProgressAndOnHold(AppointmentStatus status) {
		Set<AppointmentStatus> editable = EnumSet.of(CHECKED_IN, IN_PROGRESS, ON_HOLD);

		assertThat(machine.isEditable(status)).isEqualTo(editable.contains(status));
	}

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void canAcceptPaymentsIsTrueOnlyForReady(AppointmentStatus status) {
		assertThat(machine.canAcceptPayments(status)).isEqualTo(status == READY);
	}
}
