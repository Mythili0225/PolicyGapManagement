package com.policygapmanagement.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.policygapmanagement.common.ApprovalCheck;
import com.policygapmanagement.common.ComparisonOperator;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.CorrectionStatus;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.common.SimulationScenario;

/**
 * Output of A05. Every list of controls is in the order BR-01 to BR-05.
 *
 * @param confirmedAt null until the officer confirms the requirements
 * @param settings device values recorded for the first run, or its draft. Empty if none were recorded.
 * @param latestRun null until the first completed assessment
 * @param request the most recent correction request, or null. Its runId tells which run it belongs to.
 * @param evidence reports of the latest response to that request
 * @param initialRun the first completed assessment, which is also the latest one if nothing was corrected
 * @param acceptedEvidence accepted reports of every request, first response first
 * @param approvalChecks what has to be true before A14 can succeed
 * @param approval null until the officer approves the device
 */
public record ReviewDetailResponse(Long reviewId, ReviewStatus status, long revision, boolean confirmed,
		Instant confirmedAt, Assignment assignment, Policy policy, List<Setting> settings, Run latestRun,
		Request request, List<Evidence> evidence, Run initialRun, List<AcceptedEvidence> acceptedEvidence,
		List<Check> approvalChecks, Approval approval) {

	/** The end date is null if none is set. */
	public record Assignment(String clientRef, String projectRef, LocalizedName projectName, String employeeRef,
			LocalizedName employeeName, String deviceRef, LocalDate startDate, LocalDate endDate) {

		static Assignment of(com.policygapmanagement.entity.Assignment assignment) {
			return new Assignment(assignment.getClientRef(), assignment.getProjectRef(), assignment.getProjectName(),
					assignment.getEmployeeRef(), assignment.getEmployeeName(), assignment.getDeviceRef(),
					assignment.getStartDate(), assignment.getEndDate());
		}

	}

	/** A frozen policy has been confirmed by a review, so its rules can no longer change. */
	public record Policy(Long policyId, String version, LocalDate effectiveDate, boolean frozen, List<Rule> rules) {
	}

	public record Rule(ControlCode controlCode, String clause, ComparisonOperator operator, String targetValue,
			String unit) {

		static Rule of(com.policygapmanagement.entity.Rule rule) {
			return new Rule(rule.getControlCode(), rule.getClause(), rule.getOperator(), rule.getTargetValue(),
					rule.getUnit());
		}

	}

	/** Values are null where a draft is incomplete. Without all three, or with an invalid value, it is not verified. */
	public record Setting(ControlCode controlCode, String observedValue, String source, Instant observedAt,
			boolean verified) {

		static Setting of(com.policygapmanagement.entity.Setting setting) {
			return new Setting(setting.getRule().getControlCode(), setting.getObservedValue(), setting.getSource(),
					setting.getObservedAt(), setting.isVerified());
		}

	}

	public record Run(Long runId, int runNo, Instant assessedAt, int passedCount, int requiredCount,
			List<Finding> findings) {
	}

	public record Finding(ControlCode controlCode, String effectiveValue, FindingOutcome outcome, String reason) {

		static Finding of(com.policygapmanagement.entity.Finding finding) {
			return new Finding(finding.getSetting().getRule().getControlCode(), finding.getEffectiveValue(),
					finding.getOutcome(), finding.getReason());
		}

	}

	/**
	 * @param response the latest response, or null while IT has not answered
	 * @param history every response to this request, latest first
	 * @param scenarios what A09 can simulate now. Empty if the request waits for no response or the demo is off.
	 */
	public record Request(Long correctionId, Long runId, CorrectionStatus status, String ownerTeam, LocalDate dueDate,
			String instructions, List<Item> items, Response response, List<Response> history,
			List<SimulationScenario> scenarios) {
	}

	/** The previous value is the one that caused the gap. */
	public record Item(Long itemId, ControlCode controlCode, String requestedValue, String previousValue) {

		static Item of(com.policygapmanagement.entity.CorrectionItem item) {
			return new Item(item.getId(), item.getFinding().getSetting().getRule().getControlCode(),
					item.getRequestedValue(), item.getFinding().getEffectiveValue());
		}

	}

	public record Response(Long responseId, int version, Instant submittedAt, ResponseDecision decision,
			String returnReason) {

		static Response of(com.policygapmanagement.entity.Response response) {
			return new Response(response.getId(), response.getVersion(), response.getSubmittedAt(),
					response.getDecision(), response.getReturnReason());
		}

	}

	/** Describes a report. Its storage location stays on the server. */
	public record Evidence(Long evidenceId, ControlCode controlCode, String deviceRef, String tester, Instant testedAt,
			String procedure, String observedValue, String result, Instant openedAt, Instant reviewedAt) {

		private static Evidence of(com.policygapmanagement.entity.Evidence evidence,
				com.policygapmanagement.entity.EvidenceReview mark) {
			return new Evidence(evidence.getId(),
					evidence.getItem().getFinding().getSetting().getRule().getControlCode(), evidence.getDeviceRef(),
					evidence.getTester(), evidence.getTestedAt(), evidence.getProcedure(), evidence.getObservedValue(),
					evidence.getResult(), mark == null ? null : mark.getOpenedAt(),
					mark == null ? null : mark.getReviewedAt());
		}

	}

	/** A report that settled a gap. The previous value is the one that caused it. */
	public record AcceptedEvidence(Long correctionId, int version, String previousValue, Evidence report) {
	}

	public record Check(ApprovalCheck code, boolean passed) {
	}

	/** The run is the one the officer approved. */
	public record Approval(Long runId, LocalizedName approvedBy, Instant approvedAt) {

		static Approval of(com.policygapmanagement.entity.Approval approval) {
			return new Approval(approval.getAssessment().getId(), approval.getOfficer().getOfficerName(),
					approval.getApprovedAt());
		}

	}

	/** @param approval null if there is none */
	public static ReviewDetailResponse of(com.policygapmanagement.entity.Review review, Policy policy,
			List<com.policygapmanagement.entity.Setting> settings, Run latestRun, Request request,
			List<Evidence> evidence, Run initialRun, List<AcceptedEvidence> acceptedEvidence,
			Map<ApprovalCheck, Boolean> checks, com.policygapmanagement.entity.Approval approval) {
		return new ReviewDetailResponse(review.getId(), review.getStatus(), review.getRevision(),
				review.getConfirmedAt() != null, review.getConfirmedAt(), Assignment.of(review.getAssignment()), policy,
				settings(settings), latestRun, request, evidence, initialRun, acceptedEvidence,
				checks.entrySet().stream().map(check -> new Check(check.getKey(), check.getValue())).toList(),
				approval == null ? null : Approval.of(approval));
	}

	public static List<Setting> settings(Collection<com.policygapmanagement.entity.Setting> settings) {
		return inOrder(settings, Setting::of, Setting::controlCode);
	}

	public static List<Finding> findings(Collection<com.policygapmanagement.entity.Finding> findings) {
		return inOrder(findings, Finding::of, Finding::controlCode);
	}

	public static Policy policy(com.policygapmanagement.entity.Policy policy,
			List<com.policygapmanagement.entity.Rule> rules, boolean frozen) {
		return new Policy(policy.getId(), policy.getVersion(), policy.getEffectiveDate(), frozen,
				inOrder(rules, Rule::of, Rule::controlCode));
	}

	public static Run run(com.policygapmanagement.entity.Assessment run,
			List<com.policygapmanagement.entity.Finding> findings) {
		return new Run(run.getId(), run.getRunNo(), run.getAssessedAt(), run.getPassedCount(),
				ControlCode.values().length, findings(findings));
	}

	/** @param responses every response to the request, latest first */
	public static Request request(com.policygapmanagement.entity.Correction correction,
			List<com.policygapmanagement.entity.CorrectionItem> items,
			List<com.policygapmanagement.entity.Response> responses, List<SimulationScenario> scenarios) {
		List<Response> history = responses.stream().map(Response::of).toList();
		return new Request(correction.getId(), correction.getAssessment().getId(), correction.getStatus(),
				correction.getOwnerTeam(), correction.getDueDate(), correction.getInstructions(),
				inOrder(items, Item::of, Item::controlCode), history.isEmpty() ? null : history.getFirst(), history,
				scenarios);
	}

	public static List<Evidence> evidence(List<com.policygapmanagement.entity.Evidence> reports,
			List<com.policygapmanagement.entity.EvidenceReview> marks) {
		Map<Long, com.policygapmanagement.entity.EvidenceReview> byReport = byReport(marks);
		return inOrder(reports, report -> Evidence.of(report, byReport.get(report.getId())), Evidence::controlCode);
	}

	/** Keeps the order of the responses, each with its controls in order. */
	public static List<AcceptedEvidence> acceptedEvidence(List<com.policygapmanagement.entity.Evidence> reports,
			List<com.policygapmanagement.entity.EvidenceReview> marks) {
		Map<Long, com.policygapmanagement.entity.EvidenceReview> byReport = byReport(marks);
		return reports.stream()
			.map(report -> new AcceptedEvidence(report.getResponse().getCorrection().getId(),
					report.getResponse().getVersion(), report.getItem().getFinding().getEffectiveValue(),
					Evidence.of(report, byReport.get(report.getId()))))
			.sorted(Comparator.comparing(AcceptedEvidence::correctionId)
				.thenComparing(accepted -> accepted.report().controlCode()))
			.toList();
	}

	private static Map<Long, com.policygapmanagement.entity.EvidenceReview> byReport(
			List<com.policygapmanagement.entity.EvidenceReview> marks) {
		return marks.stream()
			.collect(Collectors.toMap(com.policygapmanagement.entity.EvidenceReview::getId, Function.identity()));
	}

	private static <E, D> List<D> inOrder(Collection<E> entities, Function<E, D> convert,
			Function<D, ControlCode> control) {
		return entities.stream().map(convert).sorted(Comparator.comparing(control)).toList();
	}

}
