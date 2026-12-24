package com.tomas.vetclinic.common;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ErrorResponse> handleApiException(ApiException ex, HttpServletRequest request) {
		return build(ex.getStatus(), ex.getMessage(), request, List.of());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleInvalidBody(MethodArgumentNotValidException ex,
			HttpServletRequest request) {
		List<ErrorDetail> details = new ArrayList<>();
		for (ObjectError error : ex.getBindingResult().getAllErrors()) {
			String field = error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName();
			details.add(new ErrorDetail(field, error.getDefaultMessage()));
		}
		return build(HttpStatus.BAD_REQUEST, "Validation failed", request, details);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	public ResponseEntity<ErrorResponse> handleMethodValidation(HandlerMethodValidationException ex,
			HttpServletRequest request) {
		List<ErrorDetail> details = new ArrayList<>();
		ex.getParameterValidationResults().forEach(result -> {
			String parameter = result.getMethodParameter().getParameterName();
			result.getResolvableErrors().forEach(error -> {
				String field = error instanceof FieldError fieldError ? fieldError.getField() : parameter;
				details.add(new ErrorDetail(field, error.getDefaultMessage()));
			});
		});
		return build(HttpStatus.BAD_REQUEST, "Validation failed", request, details);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex,
			HttpServletRequest request) {
		List<ErrorDetail> details = ex.getConstraintViolations().stream()
				.map(violation -> new ErrorDetail(violation.getPropertyPath().toString(), violation.getMessage()))
				.toList();
		return build(HttpStatus.BAD_REQUEST, "Validation failed", request, details);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex,
			HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "Malformed or unreadable request body", request, List.of());
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
			HttpServletRequest request) {
		String message = "Invalid value for parameter '" + ex.getName() + "'";
		return build(HttpStatus.BAD_REQUEST, message, request,
				List.of(new ErrorDetail(ex.getName(), "Invalid value")));
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex,
			HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "Missing required parameter '" + ex.getParameterName() + "'", request,
				List.of(new ErrorDetail(ex.getParameterName(), "Parameter is required")));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex,
			HttpServletRequest request) {
		log.warn("Data integrity violation on {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
		return build(HttpStatus.CONFLICT, "The operation conflicts with existing data", request, List.of());
	}

	/**
	 * A concurrent change won the {@code @Version} check. Mapped on the common parent, which also covers
	 * {@code ObjectOptimisticLockingFailureException}. It serves every change to an appointment, so the message is
	 * generic.
	 */
	@ExceptionHandler(OptimisticLockingFailureException.class)
	public ResponseEntity<ErrorResponse> handleOptimisticLock(OptimisticLockingFailureException ex,
			HttpServletRequest request) {
		log.warn("Optimistic lock conflict on {}: {}", request.getRequestURI(), ex.getMessage());
		return build(HttpStatus.CONFLICT, "The appointment was modified concurrently, reload and retry", request,
				List.of());
	}

	/**
	 * Backstop for a sort property Spring Data cannot resolve. The endpoints check an allow-list first
	 * ({@link SortProperties}), so this only fires for a list that forgot to. Only this sort-related case is mapped,
	 * never other data-access exceptions.
	 */
	@ExceptionHandler(PropertyReferenceException.class)
	public ResponseEntity<ErrorResponse> handleUnknownSortProperty(PropertyReferenceException ex,
			HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "Cannot sort by '" + ex.getPropertyName() + "'", request, List.of());
	}

	@ExceptionHandler(InvalidDataAccessApiUsageException.class)
	public ResponseEntity<ErrorResponse> handleInvalidDataAccessUsage(InvalidDataAccessApiUsageException ex,
			HttpServletRequest request) {
		if (ex.getCause() instanceof PropertyReferenceException cause) {
			return handleUnknownSortProperty(cause, request);
		}
		return handleUnexpected(ex, request);
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
		return build(HttpStatus.FORBIDDEN, "Access denied", request, List.of());
	}

	@ExceptionHandler(AuthenticationException.class)
	public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex,
			HttpServletRequest request) {
		return build(HttpStatus.UNAUTHORIZED, "Authentication is required or the token is invalid", request,
				List.of());
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
		if (ex instanceof org.springframework.web.ErrorResponse springError
				&& springError.getStatusCode().is4xxClientError()) {
			HttpStatusCode code = springError.getStatusCode();
			HttpStatus status = HttpStatus.valueOf(code.value());
			return build(status, status.getReasonPhrase(), request, List.of());
		}
		log.error("Unexpected error on {}", request.getRequestURI(), ex);
		return build(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected internal error", request, List.of());
	}

	private ResponseEntity<ErrorResponse> build(HttpStatus status, String message, HttpServletRequest request,
			List<ErrorDetail> details) {
		return ResponseEntity.status(status)
				.body(ErrorResponse.of(status, message, request.getRequestURI(), details));
	}
}
