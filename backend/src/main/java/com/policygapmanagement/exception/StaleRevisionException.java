package com.policygapmanagement.exception;

/** The review has changed since the browser loaded it, or the request does not say which revision it saw. */
public class StaleRevisionException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final long revision;

	public StaleRevisionException(long revision) {
		this.revision = revision;
	}

	/** The current revision. */
	public long revision() {
		return revision;
	}

}
