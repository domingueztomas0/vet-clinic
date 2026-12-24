package com.tomas.vetclinic.common;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.data.core.TypeInformation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Throwaway controller used only by the tests to trigger every error type.
 */
@RestController
@RequestMapping("/test-errors")
class ErrorProbeController {

	record Payload(@NotBlank(message = "name must not be blank") String name) {
	}

	@PostMapping("/validation")
	String validation(@Valid @RequestBody Payload payload) {
		return payload.name();
	}

	@GetMapping("/param-validation")
	String paramValidation(@RequestParam @Min(value = 1, message = "must be at least 1") int page) {
		return "ok";
	}

	@GetMapping("/constraint-violation")
	String constraintViolation() {
		var validator = Validation.buildDefaultValidatorFactory().getValidator();
		java.util.Set<ConstraintViolation<Payload>> violations = validator.validate(new Payload(" "));
		throw new ConstraintViolationException(violations);
	}

	@GetMapping("/type-mismatch/{id}")
	String typeMismatch(@org.springframework.web.bind.annotation.PathVariable long id) {
		return String.valueOf(id);
	}

	@GetMapping("/not-found")
	String notFound() {
		throw new NotFoundException("Pet 42 not found");
	}

	@GetMapping("/conflict")
	String conflict() {
		throw new ConflictException("Chip number already exists");
	}

	@GetMapping("/business-rule")
	String businessRule() {
		throw new BusinessRuleException("Balance must be zero");
	}

	@GetMapping("/data-integrity")
	String dataIntegrity() {
		throw new DataIntegrityViolationException("Unique index violated: SECRET_TABLE(CHIP)");
	}

	@GetMapping("/optimistic-lock")
	String optimisticLock() {
		throw new org.springframework.orm.ObjectOptimisticLockingFailureException("SECRET_ENTITY", 42L);
	}

	@GetMapping("/optimistic-locking-failure")
	String optimisticLockingFailure() {
		throw new org.springframework.dao.OptimisticLockingFailureException("version check failed");
	}

	@GetMapping("/unknown-sort-property")
	String unknownSortProperty() {
		throw new PropertyReferenceException("bogus", TypeInformation.of(Payload.class), java.util.List.of());
	}

	@GetMapping("/wrapped-unknown-sort-property")
	String wrappedUnknownSortProperty() {
		throw new org.springframework.dao.InvalidDataAccessApiUsageException("wrapped",
				new PropertyReferenceException("bogus", TypeInformation.of(Payload.class), java.util.List.of()));
	}

	@GetMapping("/invalid-data-access-usage")
	String invalidDataAccessUsage() {
		throw new org.springframework.dao.InvalidDataAccessApiUsageException("server bug with internal details");
	}

	@GetMapping("/unexpected")
	String unexpected() {
		throw new IllegalStateException("boom with internal details");
	}
}
