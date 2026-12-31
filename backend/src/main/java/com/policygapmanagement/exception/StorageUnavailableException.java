package com.policygapmanagement.exception;

/** The storage of the test reports did not answer or refused the request. */
public class StorageUnavailableException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public StorageUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}

}
