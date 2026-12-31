package com.policygapmanagement.exception;

/** A test report does not prove what it should, for example because it names another device. */
public class EvidenceRejectedException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public EvidenceRejectedException(String reason) {
		super(reason);
	}

}
