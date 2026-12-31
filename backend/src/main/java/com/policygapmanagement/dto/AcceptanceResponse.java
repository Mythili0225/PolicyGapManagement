package com.policygapmanagement.dto;

import com.policygapmanagement.common.ReviewStatus;

/**
 * Output of A13.
 *
 * @param latestRun the new run with its five findings, in the form of A05
 * @param request the closed request, in the form of A05
 */
public record AcceptanceResponse(Long reviewId, ReviewStatus status, long revision, Long runId, int passedCount,
		ReviewDetailResponse.Run latestRun, ReviewDetailResponse.Request request) {
}
