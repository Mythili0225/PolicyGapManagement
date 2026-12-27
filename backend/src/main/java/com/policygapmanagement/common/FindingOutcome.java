package com.policygapmanagement.common;

/**
 * Result for one control. {@code UNVERIFIED} describes incomplete draft settings only: the database
 * rejects a completed run that contains it.
 */
public enum FindingOutcome {

	PASS, GAP, UNVERIFIED

}
