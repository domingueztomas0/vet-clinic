package com.tomas.vetclinic.employee;

final class SpecializationRule {

	private SpecializationRule() {
	}

	/**
	 * A specialization is optional, and it may only be present for VET employees. A missing role is reported by the
	 * role's own constraint, so it passes here.
	 */
	static boolean isAllowed(Role role, String specialization) {
		if (role == null || role == Role.VET) {
			return true;
		}
		return specialization == null || specialization.isBlank();
	}
}
