package com.policygapmanagement.common;

import java.util.regex.Pattern;

/**
 * The five controls, declared in the order BR-01 to BR-05 used by screens and reports. Each has one way of
 * comparing and a fixed set of targets. A screen lock is a maximum of 1 to 60 minutes, as in the mockup. Devices
 * can report longer times.
 */
public enum ControlCode {

	USB(ComparisonOperator.EQ, "ALLOWED|BLOCKED"),

	MAIL(ComparisonOperator.EQ, "ALLOWED|BLOCKED"),

	LOCK(ComparisonOperator.LTE, "[1-9]|[1-5][0-9]|60", "[1-9][0-9]*"),

	DISK(ComparisonOperator.EQ, "ENABLED|DISABLED"),

	FIREWALL(ComparisonOperator.EQ, "ENABLED|DISABLED");

	private final ComparisonOperator operator;

	private final Pattern targets;

	private final Pattern observations;

	ControlCode(ComparisonOperator operator, String values) {
		this(operator, values, values);
	}

	ControlCode(ComparisonOperator operator, String targets, String observations) {
		this.operator = operator;
		this.targets = Pattern.compile(targets);
		this.observations = Pattern.compile(observations);
	}

	public ComparisonOperator operator() {
		return operator;
	}

	/** Whether an agreement can require this value. */
	public boolean allowsTarget(String value) {
		return value != null && targets.matcher(value).matches();
	}

	/** Whether a device value can be compared. Anything else stays unverified. */
	public boolean allowsObservation(String value) {
		return value != null && observations.matcher(value).matches();
	}

}
