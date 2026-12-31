package com.policygapmanagement.dto;

import java.time.Instant;
import java.util.List;

import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.entity.Rule;

/** Output of A06: the confirmed policy and the revision for the next command. */
public record PolicyConfirmationResponse(Long reviewId, ReviewStatus status, long revision, Instant confirmedAt,
		ReviewDetailResponse.Policy policy) {

	public static PolicyConfirmationResponse of(Review review, List<Rule> rules) {
		return new PolicyConfirmationResponse(review.getId(), review.getStatus(), review.getRevision(),
				review.getConfirmedAt(), ReviewDetailResponse.policy(review.getPolicy(), rules, true));
	}

}
