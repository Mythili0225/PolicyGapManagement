package com.policygapmanagement.exception;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.policygapmanagement.dto.ErrorResponse;

/** Turns exceptions from controllers into the designed error codes. */
@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	private final ApiErrors errors;

	public ApiExceptionHandler(ApiErrors errors) {
		this.errors = errors;
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> signInFailed(AuthenticationException ex, HttpServletRequest request) {
		// For example a lost database connection, which is not the officer's fault.
		if (ex instanceof AuthenticationServiceException) {
			return unexpected(ex, request);
		}
		return errors.response(ErrorCode.AUTH, request);
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> denied(AccessDeniedException ex, HttpServletRequest request) {
		return errors.response(ErrorCode.DENIED, request);
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
		return errors.response(ErrorCode.REQUEST, request);
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> missing(RecordMissingException ex, HttpServletRequest request) {
		return errors.response(ErrorCode.MISSING, request);
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> policyRejected(PolicyRejectedException ex, HttpServletRequest request) {
		return errors.response(ErrorCode.POLICY, request, null, ex.fields());
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> inputRejected(InputRejectedException ex, HttpServletRequest request) {
		return errors.response(ErrorCode.REQUEST, request, null, ex.fields());
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> evidenceRejected(EvidenceRejectedException ex, HttpServletRequest request) {
		log.warn("Evidence rejected: {}", ex.getMessage());
		return errors.response(ErrorCode.EVIDENCE, request);
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> storageUnavailable(StorageUnavailableException ex, HttpServletRequest request) {
		log.error("Evidence storage failed", ex);
		return errors.response(ErrorCode.STORAGE, request);
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> wrongState(ReviewStateException ex, HttpServletRequest request) {
		return errors.response(ErrorCode.STATE, request);
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> stale(StaleRevisionException ex, HttpServletRequest request) {
		return errors.response(ErrorCode.STALE, request, ex.revision(), null);
	}

	/** Another command changed the review while this one was running. */
	@ExceptionHandler
	ResponseEntity<ErrorResponse> overtaken(OptimisticLockingFailureException ex, HttpServletRequest request) {
		return errors.response(ErrorCode.STALE, request);
	}

	/** An ID in the path that is not a number names no record. Any other wrong type is invalid input. */
	@ExceptionHandler
	ResponseEntity<ErrorResponse> wrongType(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
		boolean path = ex.getParameter().hasParameterAnnotation(PathVariable.class);
		return errors.response(path ? ErrorCode.MISSING : ErrorCode.REQUEST, request);
	}

	@ExceptionHandler
	ResponseEntity<ErrorResponse> unexpected(Exception ex, HttpServletRequest request) {
		// Spring's own exceptions, such as an unknown path or an unsupported content type.
		if (ex instanceof org.springframework.web.ErrorResponse known && known.getStatusCode().is4xxClientError()) {
			int status = known.getStatusCode().value();
			boolean noSuchRoute = status == HttpStatus.NOT_FOUND.value()
					|| status == HttpStatus.METHOD_NOT_ALLOWED.value();
			return errors.response(noSuchRoute ? ErrorCode.MISSING : ErrorCode.REQUEST, request);
		}
		log.error("Unexpected failure", ex);
		return errors.response(ErrorCode.SAVE, request);
	}

}
