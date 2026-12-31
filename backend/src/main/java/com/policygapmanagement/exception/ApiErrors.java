package com.policygapmanagement.exception;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import com.policygapmanagement.config.TraceIdFilter;
import com.policygapmanagement.dto.ErrorResponse;

/** Builds and logs API errors, for controllers and for the security filters that run before them. */
@Component
public class ApiErrors {

	private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

	private final JsonMapper json;

	public ApiErrors(JsonMapper json) {
		this.json = json;
	}

	public ResponseEntity<ErrorResponse> response(ErrorCode code, HttpServletRequest request) {
		return response(code, request, null, null);
	}

	/** Null details are left out. */
	ResponseEntity<ErrorResponse> response(ErrorCode code, HttpServletRequest request, Long revision,
			List<String> fields) {
		// The fixed content type also applies if the client asked for something else, such as HTML.
		return ResponseEntity.status(code.status())
			.contentType(MediaType.APPLICATION_JSON)
			.body(body(code, request, revision, fields));
	}

	public void write(ErrorCode code, HttpServletRequest request, HttpServletResponse response) throws IOException {
		response.setStatus(code.status().value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.getOutputStream().write(json.writeValueAsBytes(body(code, request, null, null)));
	}

	private static ErrorResponse body(ErrorCode code, HttpServletRequest request, Long revision, List<String> fields) {
		log.info("Request rejected: code={} route={} {}", code, request.getMethod(), request.getRequestURI());
		return new ErrorResponse(code, code.messageKey(), MDC.get(TraceIdFilter.TRACE_ID), revision, fields);
	}

}
