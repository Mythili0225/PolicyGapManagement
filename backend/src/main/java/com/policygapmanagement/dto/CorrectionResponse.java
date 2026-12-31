package com.policygapmanagement.dto;

import com.policygapmanagement.common.ReviewStatus;

/**
 * Output of A08.
 *
 * @param request the saved request in the form of A05. Its items are the failed controls.
 */
public record CorrectionResponse(Long reviewId, ReviewStatus status, long revision, Long correctionId,
		ReviewDetailResponse.Request request) {
}
