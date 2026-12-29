package com.policygapmanagement.exception;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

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

	/** A body that is not valid JSON, or a parameter of the wrong type, such as an unknown status. */
	@ExceptionHandler({ HttpMessageNotReadableException.class, TypeMismatchException.class })
	ResponseEntity<ErrorResponse> unreadable(HttpServletRequest request) {
		return errors.response(ErrorCode.REQUEST, request);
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
