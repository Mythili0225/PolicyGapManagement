package com.policygapmanagement.dto;

import java.util.List;

import com.policygapmanagement.common.ReviewStatus;

/**
 * Output of A09.
 *
 * @param request the request with its new response, in the form of A05
 * @param evidence descriptions of the new reports, in the form of A05
 */
public record SimulationResponse(Long reviewId, ReviewStatus status, long revision, Long responseId, int version,
		List<Long> evidenceIds, ReviewDetailResponse.Request request, List<ReviewDetailResponse.Evidence> evidence) {
}
