package com.policygapmanagement.service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.policygapmanagement.common.ApprovalCheck;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.CorrectionStatus;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.repository.CorrectionRepository;
import com.policygapmanagement.repository.FindingRepository;

/**
 * Decides whether a device can be approved. A05 shows the result as a checklist and A14 enforces it. The database
 * checks the last three again when an approval is saved (V6).
 */
@Component
class ApprovalRules {

	private final FindingRepository findings;

	private final CorrectionRepository corrections;

	ApprovalRules(FindingRepository findings, CorrectionRepository corrections) {
		this.findings = findings;
		this.corrections = corrections;
	}

	/**
	 * Every check with its result, in display order. Without an assessment, only the first one can hold.
	 * @param run the latest run of the review, or null
	 * @param results its findings
	 */
	Map<ApprovalCheck, Boolean> check(Review review, Assessment run, List<Finding> results) {
		Map<ApprovalCheck, Boolean> checks = new EnumMap<>(ApprovalCheck.class);
		checks.put(ApprovalCheck.REQUIREMENTS_CONFIRMED, review.getConfirmedAt() != null);
		checks.put(ApprovalCheck.CONTROLS_PASSED, run != null && allPass(results));
		checks.put(ApprovalCheck.CORRECTIONS_CLOSED, run != null
				&& corrections.findByAssessmentReviewIdAndStatus(review.getId(), CorrectionStatus.OPEN).isEmpty());
		checks.put(ApprovalCheck.EVIDENCE_REVIEWED,
				run != null && followsFromAcceptedResponse(run) && findings.findUnprovenIds(review.getId()).isEmpty());
		return checks;
	}

	private static boolean allPass(List<Finding> results) {
		int controls = ControlCode.values().length;
		return results.size() == controls
				&& results.stream().allMatch(finding -> finding.getOutcome() == FindingOutcome.PASS)
				&& results.stream()
					.map(finding -> finding.getSetting().getRule().getControlCode())
					.distinct()
					.count() == controls;
	}

	private static boolean followsFromAcceptedResponse(Assessment run) {
		Response response = run.getResponse();
		return run.getRunNo() == 1 || response != null && response.getDecision() == ResponseDecision.ACCEPTED;
	}

}
