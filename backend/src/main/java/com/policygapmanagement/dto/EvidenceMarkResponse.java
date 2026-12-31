package com.policygapmanagement.dto;

import java.time.Instant;

/**
 * Output of A11.
 *
 * @param reviewedAt null until the officer marks the report as reviewed
 */
public record EvidenceMarkResponse(Long reviewId, long revision, Long evidenceId, Instant openedAt,
		Instant reviewedAt) {
}
