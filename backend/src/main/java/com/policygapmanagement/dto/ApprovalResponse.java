package com.policygapmanagement.dto;

import java.time.Instant;

import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.ReviewStatus;

/** Output of A14. */
public record ApprovalResponse(Long reviewId, ReviewStatus status, long revision, Long runId, LocalizedName approvedBy,
		Instant approvedAt) {
}
