package com.policygapmanagement.common;

/** What has to be true before a device can be approved, in the order shown on S08. */
public enum ApprovalCheck {

	/** The officer confirmed the agreement version and its requirements. */
	REQUIREMENTS_CONFIRMED,

	/** The latest assessment has five findings, one for each control, and all of them pass. */
	CONTROLS_PASSED,

	/** No correction request is open. */
	CORRECTIONS_CLOSED,

	/** Every gap ever found has an accepted and reviewed report for the assigned device. */
	EVIDENCE_REVIEWED

}
