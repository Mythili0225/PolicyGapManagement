package com.policygapmanagement.dto;

import java.util.List;

/**
 * Input of A06: the agreement and rules the officer has read, and what the officer declares about them. The
 * codes are text, so that an unknown one is reported with the rule it belongs to.
 *
 * @param effectiveDate as YYYY-MM-DD
 * @param assignmentVerified the employee, client, project and device are correct
 * @param requirementsReviewed the agreement version and all five requirements were reviewed
 */
public record PolicyConfirmationRequest(String version, String effectiveDate, List<Rule> rules,
		Boolean assignmentVerified, Boolean requirementsReviewed) {

	public record Rule(String controlCode, String clause, String operator, String targetValue) {
	}

}
