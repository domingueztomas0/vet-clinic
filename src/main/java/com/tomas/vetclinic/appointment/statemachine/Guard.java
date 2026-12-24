package com.tomas.vetclinic.appointment.statemachine;

import java.math.BigDecimal;
import java.util.function.Predicate;

/** A condition on the {@link TransitionContext} that an {@link Edge} requires, with its error description. */
public enum Guard {

	/** The pet is not soft-deleted. */
	PET_ACTIVE("the pet must not be deleted", TransitionContext::petActive),

	/** The owner of the pet is not soft-deleted. */
	OWNER_ACTIVE("the owner must not be deleted", TransitionContext::ownerActive),

	/** A non-blank reason is given. */
	REASON_PROVIDED("a reason is required", ctx -> isPresent(ctx.reason())),

	/** A non-blank diagnosis is recorded. */
	DIAGNOSIS_PROVIDED("a diagnosis is required", ctx -> isPresent(ctx.diagnosis())),

	/** The balance is exactly zero, whatever its scale. */
	ZERO_BALANCE("the balance must be exactly zero",
			ctx -> ctx.balance() != null && ctx.balance().compareTo(BigDecimal.ZERO) == 0);

	private final String description;

	private final Predicate<TransitionContext> check;

	Guard(String description, Predicate<TransitionContext> check) {
		this.description = description;
		this.check = check;
	}

	public String description() {
		return description;
	}

	boolean isSatisfiedBy(TransitionContext ctx) {
		return check.test(ctx);
	}

	private static boolean isPresent(String text) {
		return text != null && !text.isBlank();
	}
}
