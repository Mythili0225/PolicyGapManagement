package com.policygapmanagement.common;

/**
 * Audited actions of a review, from the Detailed Design, sheet 12_Outputs. {@code DRAFT_SAVED} was added later
 * for device settings that are incomplete. {@code RUN_SAVED} always means a completed assessment.
 *
 * <p>
 * Sign-in and sign-out belong in the application security log, not here.
 */
public enum AuditAction {

	POLICY_CONFIRMED, DRAFT_SAVED, RUN_SAVED, CORRECTION_CREATED, RESPONSE_SIMULATED, OPENED, REVIEWED, RETURNED,
	ACCEPTED, APPROVED, REPORT_EXPORTED

}
