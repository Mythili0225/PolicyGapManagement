package com.policygapmanagement.service;

import java.time.Instant;
import java.util.List;

import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.entity.Approval;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.CorrectionItem;
import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.entity.EvidenceReview;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.entity.Rule;

/**
 * The records behind the report of an approved review. Use it inside the transaction that read them.
 *
 * @param controls in the order BR-01 to BR-05
 * @param requests every correction request, first one first
 */
record ReportData(Review review, Approval approval, Instant generatedAt, Assessment initialRun,
		List<Control> controls, List<Request> requests) {

	/** @param evidence the accepted report of the last correction, or null if none was needed */
	record Control(Rule rule, Finding initial, Finding approved, Report evidence) {

		ControlCode code() {
			return rule.getControlCode();
		}

	}

	record Request(Correction correction, List<CorrectionItem> items, List<Reply> replies) {

		boolean covers(ControlCode control) {
			return items.stream().anyMatch(item -> controlOf(item) == control);
		}

	}

	/** One version of the IT response. */
	record Reply(Response response, List<Report> reports) {
	}

	/** @param mark null if the officer has not opened the report, as before returning it */
	record Report(Evidence evidence, EvidenceReview mark) {

		ControlCode control() {
			return controlOf(evidence.getItem());
		}

	}

	Assessment approvedRun() {
		return approval.getAssessment();
	}

	/** The reference that names this report. */
	String reference() {
		return "REV-" + review.getId();
	}

	static ControlCode controlOf(CorrectionItem item) {
		return item.getFinding().getSetting().getRule().getControlCode();
	}

}
