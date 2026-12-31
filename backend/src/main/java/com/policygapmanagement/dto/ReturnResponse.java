package com.policygapmanagement.dto;

import com.policygapmanagement.common.ReviewStatus;

/**
 * Output of A12.
 *
 * @param version the returned version of the response
 * @param request the request, open again, in the form of A05
 */
public record ReturnResponse(Long reviewId, ReviewStatus status, long revision, Long responseId, int version,
		ReviewDetailResponse.Request request) {
}
