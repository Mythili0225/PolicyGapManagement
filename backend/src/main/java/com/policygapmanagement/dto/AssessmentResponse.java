package com.policygapmanagement.dto;

import java.time.Instant;
import java.util.List;

import com.policygapmanagement.common.ReviewStatus;

/** Output of A07: a completed assessment, or a draft that still needs information. */
public sealed interface AssessmentResponse {

	/** Findings and settings are in the order BR-01 to BR-05. */
	record Completed(Long reviewId, ReviewStatus status, long revision, Long runId, int runNo, Instant assessedAt,
			int passedCount, int requiredCount, List<ReviewDetailResponse.Finding> findings,
			List<ReviewDetailResponse.Setting> settings) implements AssessmentResponse {
	}

	/**
	 * Saved without a run or findings.
	 *
	 * @param fields what is missing or invalid: {@code source}, {@code observedAt} or a control code
	 */
	record Draft(String code, String messageKey, Long reviewId, ReviewStatus status, long revision,
			List<String> fields, List<ReviewDetailResponse.Setting> settings) implements AssessmentResponse {

		public Draft(Long reviewId, ReviewStatus status, long revision, List<String> fields,
				List<ReviewDetailResponse.Setting> settings) {
			this("INCOMPLETE", "M05", reviewId, status, revision, fields, settings);
		}

	}

}
