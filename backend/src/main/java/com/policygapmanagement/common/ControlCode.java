package com.policygapmanagement.common;

import java.util.regex.Pattern;

/**
 * The five controls, declared in the order BR-01 to BR-05 used by screens and reports. Each has one way of
 * comparing and a fixed set of targets. A screen lock is a maximum of 1 to 60 minutes, as in the mockup.
 */
public enum ControlCode {

	USB(ComparisonOperator.EQ, "ALLOWED|BLOCKED"),

	MAIL(ComparisonOperator.EQ, "ALLOWED|BLOCKED"),

	LOCK(ComparisonOperator.LTE, "[1-9]|[1-5][0-9]|60"),

	DISK(ComparisonOperator.EQ, "ENABLED|DISABLED"),

	FIREWALL(ComparisonOperator.EQ, "ENABLED|DISABLED");

	private final ComparisonOperator operator;

	private final Pattern targets;

	ControlCode(ComparisonOperator operator, String targets) {
		this.operator = operator;
		this.targets = Pattern.compile(targets);
	}

	public ComparisonOperator operator() {
		return operator;
	}

	/** Whether an agreement can require this value. */
	public boolean allowsTarget(String value) {
		return value != null && targets.matcher(value).matches();
	}

}
