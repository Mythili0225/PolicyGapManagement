package com.policygapmanagement.common;

/** Steps of a review. A preloaded review starts at {@code REVIEW_REQUIREMENTS}. */
public enum ReviewStatus {

	REVIEW_REQUIREMENTS, READY_TO_ASSESS, EVIDENCE_NEEDED, GAPS_FOUND, IN_PROGRESS, REVIEW_EVIDENCE, READY_FOR_APPROVAL,
	APPROVED

}
