package com.policygapmanagement.repository;

import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.entity.Assignment;

/**
 * One row of the review list.
 * @param passedCount from the latest completed run, or null if there is none
 * @param openGapCount gaps found by that same run. Gaps of earlier runs are history.
 */
public record AssignedReview(Long reviewId, ReviewStatus status, long revision, Assignment assignment,
		Integer passedCount, long openGapCount) {
}
