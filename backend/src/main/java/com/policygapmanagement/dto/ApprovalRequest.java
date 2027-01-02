package com.policygapmanagement.dto;

/**
 * Input of A14. Who approves and when is never taken from the request.
 *
 * @param runId the assessment the officer has seen
 * @param confirmed the officer explicitly confirms the decision
 */
public record ApprovalRequest(Long runId, Boolean confirmed) {
}
