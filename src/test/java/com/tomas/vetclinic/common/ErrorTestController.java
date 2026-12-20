package com.tomas.vetclinic.common;

import java.util.Set;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only controller that triggers each error type so the error contract can be tested. It is kept because no
 * business endpoint can raise an unexpected exception, a constraint violation or a lock conflict on demand.
 */
@RestController
@RequestMapping("/test-errors")
class ErrorTestController {

	record Payload(@NotBlank(message = "must not be blank") String name) {
	}

	@PostMapping("/validation")
	String validation(@Valid @RequestBody Payload payload) {
		return payload.name();
	}

	@GetMapping("/not-found")
	String notFound() {
		throw new NotFoundException("Thing 7 not found");
	}

	@GetMapping("/conflict")
	String conflict() {
		throw new ConflictException("Thing already exists");
	}

	@GetMapping("/business-rule")
	String businessRule() {
		throw new BusinessRuleException("Rule violated");
	}

	@GetMapping("/data-integrity")
	String dataIntegrity() {
		throw new DataIntegrityViolationException("could not execute statement; constraint [UK_SECRET_NAME]");
	}

	@GetMapping("/optimistic-lock")
	String optimisticLock() {
		throw new ObjectOptimisticLockingFailureException("SecretEntity", 7L);
	}

	@GetMapping("/constraint-violation")
	String constraintViolation() {
		Set<ConstraintViolation<?>> none = Set.of();
		throw new ConstraintViolationException("invalid", none);
	}

	@GetMapping("/param-validation")
	String paramValidation(@RequestParam @Min(value = 1, message = "must be at least 1") int size) {
		return String.valueOf(size);
	}

	@GetMapping("/type-mismatch/{id}")
	String typeMismatch(@PathVariable Long id) {
		return String.valueOf(id);
	}

	@GetMapping("/unexpected")
	String unexpected() {
		throw new IllegalStateException("internal secret detail");
	}
}
