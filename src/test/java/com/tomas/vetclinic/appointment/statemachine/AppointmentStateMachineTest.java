package com.tomas.vetclinic.appointment.statemachine;

import static com.tomas.vetclinic.appointment.AppointmentStatus.BOOKED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CANCELLED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CHECKED_IN;
import static com.tomas.vetclinic.appointment.AppointmentStatus.CLOSED;
import static com.tomas.vetclinic.appointment.AppointmentStatus.IN_PROGRESS;
import static com.tomas.vetclinic.appointment.AppointmentStatus.ON_HOLD;
import static com.tomas.vetclinic.appointment.AppointmentStatus.PAID;
import static com.tomas.vetclinic.appointment.AppointmentStatus.READY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.tomas.vetclinic.appointment.AppointmentStatus;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.employee.Role;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

/** Pure unit tests of the lifecycle rules. No Spring context. */
class AppointmentStateMachineTest {

	private static final Long ADMIN_ID = 1L;

	private static final Long VET_ID = 2L;

	private static final Long OTHER_VET_ID = 3L;

	/** One allowed edge, written down independently of the production table. */
	record Expected(AppointmentStatus from, AppointmentStatus to, TransitionKind kind, Role role) {

		@Override
		public String toString() {
			return from + " to " + to + " by " + role + " (" + kind + ")";
		}

		boolean needsReason() {
			return kind != TransitionKind.FORWARD || (from == IN_PROGRESS && to == ON_HOLD);
		}
	}

	private static final List<Expected> ALLOWED = List.of(
			new Expected(BOOKED, CHECKED_IN, TransitionKind.FORWARD, Role.ADMIN),
			new Expected(CHECKED_IN, IN_PROGRESS, TransitionKind.FORWARD, Role.VET),
			new Expected(IN_PROGRESS, ON_HOLD, TransitionKind.FORWARD, Role.VET),
			new Expected(ON_HOLD, IN_PROGRESS, TransitionKind.FORWARD, Role.VET),
			new Expected(IN_PROGRESS, READY, TransitionKind.FORWARD, Role.VET),
			new Expected(READY, PAID, TransitionKind.FORWARD, Role.ADMIN),
			new Expected(PAID, CLOSED, TransitionKind.FORWARD, Role.ADMIN),
			new Expected(BOOKED, CANCELLED, TransitionKind.CANCEL, Role.ADMIN),
			new Expected(CHECKED_IN, CANCELLED, TransitionKind.CANCEL, Role.ADMIN),
			new Expected(CHECKED_IN, BOOKED, TransitionKind.ROLLBACK, Role.ADMIN),
			new Expected(IN_PROGRESS, CHECKED_IN, TransitionKind.ROLLBACK, Role.ADMIN),
			new Expected(ON_HOLD, IN_PROGRESS, TransitionKind.ROLLBACK, Role.ADMIN),
			new Expected(READY, IN_PROGRESS, TransitionKind.ROLLBACK, Role.ADMIN),
			new Expected(PAID, READY, TransitionKind.ROLLBACK, Role.ADMIN));

	private final AppointmentStateMachine machine = new AppointmentStateMachine();

	// ---- context helpers ----

	private static TransitionContext validContext(Role role) {
		Long actor = role == Role.ADMIN ? ADMIN_ID : VET_ID;
		return new TransitionContext(role, actor, VET_ID, "A reason", "Sprain", new BigDecimal("0.00"), true, true);
	}

	private static TransitionContext withRole(TransitionContext c, Role role) {
		return new TransitionContext(role, c.actorEmployeeId(), c.assignedVetId(), c.reason(), c.diagnosis(),
				c.balance(), c.petActive(), c.ownerActive());
	}

	private static TransitionContext withActor(TransitionContext c, Long actorId, Long assignedVetId) {
		return new TransitionContext(c.actorRole(), actorId, assignedVetId, c.reason(), c.diagnosis(), c.balance(),
				c.petActive(), c.ownerActive());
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

	private void assertRejected(AppointmentStatus from, AppointmentStatus to, TransitionContext ctx, String fragment) {
		assertThatThrownBy(() -> machine.decide(from, to, ctx)).isInstanceOf(InvalidTransitionException.class)
				.hasMessageContaining(from.name())
				.hasMessageContaining(to.name())
				.hasMessageContaining(fragment);
	}

	private Transition assertAccepted(Expected e, TransitionContext ctx) {
		Transition transition = machine.decide(e.from(), e.to(), ctx);
		assertThat(transition.kind()).isEqualTo(e.kind());
		assertThat(transition.edge().from()).isEqualTo(e.from());
		assertThat(transition.edge().to()).isEqualTo(e.to());
		assertThat(transition.edge().role()).isEqualTo(e.role());
		return transition;
	}

	// ---- method sources ----

	static Stream<Arguments> allPairs() {
		return Arrays.stream(AppointmentStatus.values())
				.flatMap(from -> Arrays.stream(AppointmentStatus.values()).map(to -> Arguments.of(from, to)));
	}

	static Stream<Expected> allowedEdges() {
		return ALLOWED.stream();
	}

	static Stream<Expected> vetEdges() {
		return ALLOWED.stream().filter(e -> e.role() == Role.VET);
	}

	static Stream<Expected> adminEdges() {
		return ALLOWED.stream().filter(e -> e.role() == Role.ADMIN);
	}

	static Stream<Expected> edgesWithUniqueRole() {
		return ALLOWED.stream()
				.filter(e -> ALLOWED.stream()
						.noneMatch(other -> other.from() == e.from() && other.to() == e.to() && other.role() != e.role()));
	}

	static Stream<Expected> edgesNeedingReason() {
		return ALLOWED.stream().filter(Expected::needsReason);
	}

	static Stream<Expected> edgesNotNeedingReason() {
		return ALLOWED.stream().filter(e -> !e.needsReason());
	}

	static Stream<Expected> rollbackEdges() {
		return ALLOWED.stream().filter(e -> e.kind() == TransitionKind.ROLLBACK);
	}

	static Stream<Expected> rollbackEdgesWithoutVetForwardTwin() {
		return edgesWithUniqueRole().filter(e -> e.kind() == TransitionKind.ROLLBACK);
	}

	static Stream<Expected> edgesOtherThanReadyToPaid() {
		return ALLOWED.stream().filter(e -> !(e.from() == READY && e.to() == PAID));
	}

	static Stream<Expected> edgesOtherThanInProgressToReady() {
		return ALLOWED.stream().filter(e -> !(e.from() == IN_PROGRESS && e.to() == READY));
	}

	static Stream<Expected> edgesOtherThanBookedToCheckedIn() {
		return ALLOWED.stream().filter(e -> !(e.from() == BOOKED && e.to() == CHECKED_IN));
	}

	static Stream<Arguments> edgesWithMissingReasons() {
		return edgesNeedingReason()
				.flatMap(e -> Stream.of(null, "", "   ", "\t\n").map(reason -> Arguments.of(e, reason)));
	}

	static Stream<Arguments> terminalPairs() {
		return Stream.of(CLOSED, CANCELLED)
				.flatMap(from -> Arrays.stream(AppointmentStatus.values()).map(to -> Arguments.of(from, to)));
	}

	// ---- every (current, target) pair ----

	@ParameterizedTest(name = "{0} to {1}")
	@MethodSource("allPairs")
	void acceptsAPairOnlyForTheListedRoleWithAValidContext(AppointmentStatus from, AppointmentStatus to) {
		for (Role role : Role.values()) {
			TransitionContext ctx = validContext(role);
			List<Expected> matches = ALLOWED.stream()
					.filter(e -> e.from() == from && e.to() == to && e.role() == role)
					.toList();
			if (matches.isEmpty()) {
				assertThatThrownBy(() -> machine.decide(from, to, ctx)).isInstanceOf(InvalidTransitionException.class);
			}
			else {
				assertThat(matches).hasSize(1);
				assertAccepted(matches.get(0), ctx);
			}
		}
	}

	@Test
	void thirteenDistinctPairsAreAllowedAndTheRestAreRejected() {
		Set<String> pairs = new HashSet<>();
		for (AppointmentStatus from : AppointmentStatus.values()) {
			for (AppointmentStatus to : AppointmentStatus.values()) {
				boolean accepted = Arrays.stream(Role.values()).anyMatch(role -> {
					try {
						machine.decide(from, to, validContext(role));
						return true;
					}
					catch (InvalidTransitionException ex) {
						return false;
					}
				});
				if (accepted) {
					pairs.add(from + ">" + to);
				}
			}
		}
		assertThat(pairs).hasSize(13);
		assertThat(machine.edges()).hasSize(ALLOWED.size());
	}

	@ParameterizedTest(name = "{0} to {1} by anyone")
	@MethodSource("allPairs")
	void rejectsSelfTransitionsAndUnlistedPairsWithoutRegardToTheContext(AppointmentStatus from,
			AppointmentStatus to) {
		boolean listed = ALLOWED.stream().anyMatch(e -> e.from() == from && e.to() == to);
		if (!listed) {
			assertRejected(from, to, validContext(Role.ADMIN), "");
			assertRejected(from, to, validContext(Role.VET), "");
			assertRejected(from, to, new TransitionContext(null, null, null, null, null, null, false, false), "");
		}
	}

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void rejectsSelfTransitions(AppointmentStatus status) {
		assertRejected(status, status, validContext(Role.ADMIN), "");
		assertRejected(status, status, validContext(Role.VET), "");
	}

	// ---- roles ----

	@ParameterizedTest(name = "{0}")
	@MethodSource("edgesWithUniqueRole")
	void rejectsTheOtherRoleEvenWithAValidContext(Expected e) {
		Role other = e.role() == Role.ADMIN ? Role.VET : Role.ADMIN;

		assertRejected(e.from(), e.to(), validContext(other), "role " + other);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("allowedEdges")
	void rejectsAnActorWithoutRole(Expected e) {
		assertRejected(e.from(), e.to(), withRole(validContext(e.role()), null), "role null");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("vetEdges")
	void rejectsAVetWhoIsNotTheAssignedOne(Expected e) {
		TransitionContext ctx = withActor(validContext(Role.VET), OTHER_VET_ID, VET_ID);

		assertRejected(e.from(), e.to(), ctx, "assigned veterinarian");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("vetEdges")
	void rejectsAVetWhenActorOrAssignedVetIsUnknown(Expected e) {
		assertRejected(e.from(), e.to(), withActor(validContext(Role.VET), null, null), "assigned veterinarian");
		assertRejected(e.from(), e.to(), withActor(validContext(Role.VET), VET_ID, null), "assigned veterinarian");
		assertRejected(e.from(), e.to(), withActor(validContext(Role.VET), null, VET_ID), "assigned veterinarian");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("adminEdges")
	void anAdminIsNotRequiredToBeTheAssignedVet(Expected e) {
		assertAccepted(e, withActor(validContext(Role.ADMIN), ADMIN_ID, VET_ID));
		assertAccepted(e, withActor(validContext(Role.ADMIN), ADMIN_ID, null));
	}

	// ---- reason guard ----

	@ParameterizedTest(name = "{0} with reason [{1}]")
	@MethodSource("edgesWithMissingReasons")
	void rejectsAMissingOrBlankReasonWhereOneIsRequired(Expected e, String reason) {
		assertRejected(e.from(), e.to(), withReason(validContext(e.role()), reason), "reason");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("edgesNotNeedingReason")
	void ignoresTheReasonWhereNoneIsRequired(Expected e) {
		assertAccepted(e, withReason(validContext(e.role()), null));
		assertAccepted(e, withReason(validContext(e.role()), ""));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("edgesNeedingReason")
	void acceptsAnyNonBlankReasonWhereOneIsRequired(Expected e) {
		assertAccepted(e, withReason(validContext(e.role()), "x"));
	}

	// ---- diagnosis guard ----

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "   ", "\t\n" })
	void rejectsReadyWithAMissingOrBlankDiagnosis(String diagnosis) {
		assertRejected(IN_PROGRESS, READY, withDiagnosis(validContext(Role.VET), diagnosis), "diagnosis");
	}

	@Test
	void acceptsReadyWithADiagnosis() {
		Transition transition = machine.decide(IN_PROGRESS, READY, withDiagnosis(validContext(Role.VET), "Sprain"));

		assertThat(transition.kind()).isEqualTo(TransitionKind.FORWARD);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("edgesOtherThanInProgressToReady")
	void otherEdgesDoNotNeedADiagnosis(Expected e) {
		assertAccepted(e, withDiagnosis(validContext(e.role()), null));
	}

	// ---- balance guard ----

	@ParameterizedTest
	@ValueSource(strings = { "0.01", "-0.01", "100.00", "0.001", "-100.00" })
	void rejectsPaidWhenTheBalanceIsNotZero(String balance) {
		assertRejected(READY, PAID, withBalance(validContext(Role.ADMIN), new BigDecimal(balance)), "balance");
	}

	@Test
	void rejectsPaidWhenTheBalanceIsUnknown() {
		assertRejected(READY, PAID, withBalance(validContext(Role.ADMIN), null), "balance");
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "0.0", "0.00", "0.000", "-0.00" })
	void acceptsPaidWhenTheBalanceComparesEqualToZeroWhateverItsScale(String balance) {
		Transition transition = machine.decide(READY, PAID, withBalance(validContext(Role.ADMIN), new BigDecimal(balance)));

		assertThat(transition.edge().to()).isEqualTo(PAID);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("edgesOtherThanReadyToPaid")
	void otherEdgesIgnoreTheBalance(Expected e) {
		assertAccepted(e, withBalance(validContext(e.role()), new BigDecimal("12.34")));
		assertAccepted(e, withBalance(validContext(e.role()), null));
	}

	// ---- pet and owner guard ----

	@Test
	void rejectsCheckInWhenThePetIsDeleted() {
		assertRejected(BOOKED, CHECKED_IN, withPetAndOwner(validContext(Role.ADMIN), false, true), "pet");
	}

	@Test
	void rejectsCheckInWhenTheOwnerIsDeleted() {
		assertRejected(BOOKED, CHECKED_IN, withPetAndOwner(validContext(Role.ADMIN), true, false), "owner");
	}

	@Test
	void rejectsCheckInWhenPetAndOwnerAreDeleted() {
		assertRejected(BOOKED, CHECKED_IN, withPetAndOwner(validContext(Role.ADMIN), false, false), "deleted");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("edgesOtherThanBookedToCheckedIn")
	void otherEdgesIgnoreDeletedPetAndOwner(Expected e) {
		assertAccepted(e, withPetAndOwner(validContext(e.role()), false, false));
	}

	// ---- the assigned-vet edge shared with the rollback ----

	@Test
	void theAssignedVetResumesAnOnHoldAppointmentAsAForwardMove() {
		TransitionContext ctx = withReason(validContext(Role.VET), null);

		Transition transition = machine.decide(ON_HOLD, IN_PROGRESS, ctx);

		assertThat(transition.kind()).isEqualTo(TransitionKind.FORWARD);
		assertThat(transition.edge().role()).isEqualTo(Role.VET);
	}

	@Test
	void anAdminResumingAnOnHoldAppointmentIsARollbackWithAReason() {
		Transition transition = machine.decide(ON_HOLD, IN_PROGRESS, validContext(Role.ADMIN));

		assertThat(transition.kind()).isEqualTo(TransitionKind.ROLLBACK);
		assertThat(transition.edge().role()).isEqualTo(Role.ADMIN);
	}

	@Test
	void anAdminResumingAnOnHoldAppointmentNeedsAReason() {
		assertRejected(ON_HOLD, IN_PROGRESS, withReason(validContext(Role.ADMIN), " "), "reason");
		assertRejected(ON_HOLD, IN_PROGRESS, withReason(validContext(Role.ADMIN), null), "reason");
	}

	@Test
	void anotherVetCannotResumeAnOnHoldAppointment() {
		assertRejected(ON_HOLD, IN_PROGRESS, withActor(validContext(Role.VET), OTHER_VET_ID, VET_ID),
				"assigned veterinarian");
	}

	// ---- rollbacks ----

	@ParameterizedTest(name = "{0}")
	@MethodSource("rollbackEdges")
	void anAdminWithAReasonRollsBack(Expected e) {
		Transition transition = machine.decide(e.from(), e.to(), validContext(Role.ADMIN));

		assertThat(transition.kind()).isEqualTo(TransitionKind.ROLLBACK);
	}

	@Test
	void thereAreExactlyTheFiveRollbacksOfAssumption10() {
		assertThat(rollbackEdges().count()).isEqualTo(5);
		assertThat(machine.edges().stream().filter(edge -> edge.kind() == TransitionKind.ROLLBACK).count())
				.isEqualTo(5);
	}

	@ParameterizedTest(name = "{0} without a reason")
	@MethodSource("rollbackEdges")
	void aRollbackWithoutAReasonIsRejected(Expected e) {
		assertRejected(e.from(), e.to(), withReason(validContext(Role.ADMIN), null), "reason");
		assertRejected(e.from(), e.to(), withReason(validContext(Role.ADMIN), "  "), "reason");
	}

	@ParameterizedTest(name = "{0} by a vet")
	@MethodSource("rollbackEdgesWithoutVetForwardTwin")
	void aVetCannotRollBack(Expected e) {
		assertRejected(e.from(), e.to(), validContext(Role.VET), "role VET");
	}

	@ParameterizedTest
	@MethodSource("terminalPairs")
	void terminalStatusesRejectEveryTargetForEveryRole(AppointmentStatus from, AppointmentStatus to) {
		for (Role role : Role.values()) {
			assertRejected(from, to, validContext(role), "terminal");
		}
	}

	// ---- status questions ----

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void isEditableOnlyWhileCheckedInInProgressOrOnHold(AppointmentStatus status) {
		boolean expected = status == CHECKED_IN || status == IN_PROGRESS || status == ON_HOLD;

		assertThat(machine.isEditable(status)).isEqualTo(expected);
	}

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void canAcceptPaymentsOnlyWhileReady(AppointmentStatus status) {
		assertThat(machine.canAcceptPayments(status)).isEqualTo(status == READY);
	}

	@ParameterizedTest
	@EnumSource(AppointmentStatus.class)
	void isTerminalOnlyForClosedAndCancelled(AppointmentStatus status) {
		assertThat(machine.isTerminal(status)).isEqualTo(status == CLOSED || status == CANCELLED);
	}

	@Test
	void openStatusesAreExactlyTheSixNonTerminalStatuses() {
		assertThat(machine.openStatuses())
				.containsExactlyInAnyOrder(BOOKED, CHECKED_IN, IN_PROGRESS, ON_HOLD, READY, PAID);
		assertThat(machine.openStatuses()).isEqualTo(EnumSet.complementOf(EnumSet.of(CLOSED, CANCELLED)));
	}

	@Test
	void openStatusesCannotBeModifiedByACaller() {
		Set<AppointmentStatus> open = machine.openStatuses();

		assertThatThrownBy(() -> open.add(CLOSED)).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> open.remove(BOOKED)).isInstanceOf(UnsupportedOperationException.class);
	}

	// ---- error ----

	@Test
	void theRejectionIsAConflictNamingTheTransitionAndTheFailedRule() {
		TransitionContext ctx = withBalance(validContext(Role.ADMIN), new BigDecimal("0.01"));

		InvalidTransitionException ex = assertThrows(InvalidTransitionException.class,
				() -> machine.decide(READY, PAID, ctx));

		assertThat(ex).isInstanceOf(ConflictException.class);
		assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(ex).hasMessage("Cannot move appointment from READY to PAID: the balance must be exactly zero");
	}

	@Test
	void rejectsNullArguments() {
		TransitionContext ctx = validContext(Role.ADMIN);

		assertThatThrownBy(() -> machine.decide(null, PAID, ctx)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> machine.decide(READY, null, ctx)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> machine.decide(READY, PAID, null)).isInstanceOf(NullPointerException.class);
	}
}
