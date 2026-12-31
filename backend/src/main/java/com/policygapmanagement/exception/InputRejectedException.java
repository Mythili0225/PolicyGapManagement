package com.policygapmanagement.exception;

import java.util.Collection;
import java.util.List;

/** Fields that cannot be saved, not even in a draft. */
public class InputRejectedException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final List<String> fields;

	public InputRejectedException(Collection<String> fields) {
		super("Rejected: " + fields);
		this.fields = List.copyOf(fields);
	}

	public List<String> fields() {
		return fields;
	}

}
