package com.policygapmanagement.service;

import java.time.Instant;

import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.LocalizedName;

/**
 * What IT reports about one requested correction.
 *
 * @param itemId the requested correction it answers
 * @param source the kind of test
 */
public record TestReport(long itemId, ControlCode control, String deviceRef, LocalizedName tester, Instant testedAt,
		LocalizedName source, LocalizedName procedure, String observedValue, LocalizedName result) {
}
