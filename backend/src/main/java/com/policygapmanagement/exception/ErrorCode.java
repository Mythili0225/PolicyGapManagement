package com.policygapmanagement.exception;

import org.springframework.http.HttpStatus;

/** Error codes and message keys from the Detailed Design, sheet 11_Messages. */
public enum ErrorCode {

	AUTH(HttpStatus.UNAUTHORIZED, "M01"),

	DENIED(HttpStatus.FORBIDDEN, "M02"),

	MISSING(HttpStatus.NOT_FOUND, "M03"),

	REQUEST(HttpStatus.UNPROCESSABLE_CONTENT, "M06"),

	SAVE(HttpStatus.INTERNAL_SERVER_ERROR, "M11");

	private final HttpStatus status;

	private final String messageKey;

	ErrorCode(HttpStatus status, String messageKey) {
		this.status = status;
		this.messageKey = messageKey;
	}

	public HttpStatus status() {
		return status;
	}

	public String messageKey() {
		return messageKey;
	}

}
