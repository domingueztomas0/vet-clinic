package com.tomas.vetclinic.common;

import java.time.Instant;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

import org.hibernate.query.SemanticException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Maps every exception to the shared {@link ErrorResponse} JSON format.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<ErrorResponse> handleApiException(ApiException ex, HttpServletRequest request) {
		return build(ex.getStatus(), ex.getMessage(), request, List.of());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ErrorResponse> handleInvalidBody(MethodArgumentNotValidException ex, HttpServletRequest request) {
		List<ErrorResponse.FieldDetail> details = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> new ErrorResponse.FieldDetail(error.getField(), error.getDefaultMessage()))
				.toList();
		return build(HttpStatus.BAD_REQUEST, "Validation failed", request, details);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex,
			HttpServletRequest request) {
		List<ErrorResponse.FieldDetail> details = ex.getConstraintViolations().stream()
				.map(violation -> new ErrorResponse.FieldDetail(violation.getPropertyPath().toString(),
						violation.getMessage()))
				.toList();
		return build(HttpStatus.BAD_REQUEST, "Validation failed", request, details);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	ResponseEntity<ErrorResponse> handleMethodValidation(HandlerMethodValidationException ex,
			HttpServletRequest request) {
		List<ErrorResponse.FieldDetail> details = ex.getParameterValidationResults().stream()
				.flatMap(result -> result.getResolvableErrors().stream()
						.map(error -> new ErrorResponse.FieldDetail(
								result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
				.toList();
		return build(HttpStatus.BAD_REQUEST, "Validation failed", request, details);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex,
			HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "Malformed JSON request body", request, List.of());
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
			HttpServletRequest request) {
		String message = "Invalid value for parameter '" + ex.getName() + "'";
		List<ErrorResponse.FieldDetail> details = List.of(new ErrorResponse.FieldDetail(ex.getName(), message));
		return build(HttpStatus.BAD_REQUEST, message, request, details);
	}

	@ExceptionHandler(PropertyReferenceException.class)
	ResponseEntity<ErrorResponse> handleUnknownSortProperty(PropertyReferenceException ex,
			HttpServletRequest request) {
		return invalidSort(ex.getPropertyName(), request);
	}

	@ExceptionHandler(InvalidDataAccessApiUsageException.class)
	ResponseEntity<ErrorResponse> handleInvalidDataAccessUsage(InvalidDataAccessApiUsageException ex,
			HttpServletRequest request) {
		if (isSortError(ex)) {
			return invalidSort(null, request);
		}
		return handleUnexpected(ex, request);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex,
			HttpServletRequest request) {
		return build(HttpStatus.CONFLICT, "The request violates a data integrity constraint", request, List.of());
	}

	@ExceptionHandler(OptimisticLockingFailureException.class)
	ResponseEntity<ErrorResponse> handleOptimisticLock(OptimisticLockingFailureException ex,
			HttpServletRequest request) {
		return build(HttpStatus.CONFLICT, "The resource was modified by another request, please retry", request,
				List.of());
	}

	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
		HttpHeaders headers = new HttpHeaders();
		headers.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
		return build(HttpStatus.UNAUTHORIZED, ex instanceof BadCredentialsException ? ex.getMessage()
				: "Authentication is required", request, List.of(), headers);
	}

	@ExceptionHandler(AccessDeniedException.class)
	ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
		return build(HttpStatus.FORBIDDEN, "Access is denied", request, List.of());
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
		if (ex instanceof org.springframework.web.ErrorResponse springError
				&& springError.getStatusCode().is4xxClientError()) {
			return build(springError.getStatusCode(), springError.getBody().getDetail(), request, List.of());
		}
		log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
		return build(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", request, List.of());
	}

	private static boolean isSortError(Throwable ex) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof PropertyReferenceException || cause instanceof SemanticException
					|| (cause.getMessage() != null && cause.getMessage().contains("Sort expression"))) {
				return true;
			}
		}
		return false;
	}

	private ResponseEntity<ErrorResponse> invalidSort(String property, HttpServletRequest request) {
		String[] requested = request.getParameterValues("sort");
		String message = property != null ? "Invalid sort property '" + property + "'"
				: "Invalid sort property in '" + String.join("&", requested != null ? requested : new String[0]) + "'";
		return build(HttpStatus.BAD_REQUEST, message, request,
				List.of(new ErrorResponse.FieldDetail("sort", message)));
	}

	private ResponseEntity<ErrorResponse> build(HttpStatusCode statusCode, String message,
			HttpServletRequest request, List<ErrorResponse.FieldDetail> details) {
		return build(statusCode, message, request, details, new HttpHeaders());
	}

	private ResponseEntity<ErrorResponse> build(HttpStatusCode statusCode, String message,
			HttpServletRequest request, List<ErrorResponse.FieldDetail> details, HttpHeaders headers) {
		HttpStatus status = HttpStatus.valueOf(statusCode.value());
		ErrorResponse body = new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message,
				request.getRequestURI(), details);
		return ResponseEntity.status(status).headers(headers).body(body);
	}
}
