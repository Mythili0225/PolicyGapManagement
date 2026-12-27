package com.policygapmanagement.common;

/**
 * Outcome of an audited action. {@code INCOMPLETE} is used by {@link AuditAction#DRAFT_SAVED} only, and every
 * other action is a {@code SUCCESS}. Rejected requests belong in the diagnostic log, not in the audit history.
 */
public enum AuditOutcome {

	SUCCESS, INCOMPLETE

}
