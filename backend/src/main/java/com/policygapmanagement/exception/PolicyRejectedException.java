package com.policygapmanagement.exception;

import java.util.Collection;
import java.util.List;

/** The agreement, its rules or the officer's declarations are missing or wrong. */
public class PolicyRejectedException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final List<String> fields;

	public PolicyRejectedException(Collection<String> fields) {
		super("Rejected: " + fields);
		this.fields = List.copyOf(fields);
	}

	public List<String> fields() {
		return fields;
	}

}
