package com.policygapmanagement.dto;

/**
 * Input of A08. The gaps are not part of it, because the server reads them itself.
 *
 * @param runId the run the officer has seen
 * @param dueDate {@code YYYY-MM-DD}. Kept as text, so an unusable date can be named in the answer.
 */
public record CorrectionRequest(Long runId, String ownerTeam, String dueDate, String instructions) {
}
