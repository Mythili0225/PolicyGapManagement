package com.policygapmanagement.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.entity.Approval;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.CorrectionItem;
import com.policygapmanagement.entity.EvidenceReview;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.exception.ReviewStateException;
import com.policygapmanagement.repository.ApprovalRepository;
import com.policygapmanagement.repository.AssessmentRepository;
import com.policygapmanagement.repository.AuditEventRepository;
import com.policygapmanagement.repository.CorrectionItemRepository;
import com.policygapmanagement.repository.CorrectionRepository;
import com.policygapmanagement.repository.EvidenceRepository;
import com.policygapmanagement.repository.EvidenceReviewRepository;
import com.policygapmanagement.repository.FindingRepository;
import com.policygapmanagement.repository.ResponseRepository;
import com.policygapmanagement.repository.ReviewRepository;
import com.policygapmanagement.repository.RuleRepository;

/** Writes the report of an approved review (A15). It always describes the run that was approved. */
@Service
public class ReportService {

	public enum Format {

		CSV, PRINT

	}

	private final ReviewRepository reviews;

	private final ApprovalRepository approvals;

	private final RuleRepository rules;

	private final AssessmentRepository assessments;

	private final FindingRepository findings;

	private final CorrectionRepository corrections;

	private final CorrectionItemRepository items;

	private final ResponseRepository responses;

	private final EvidenceRepository evidence;

	private final EvidenceReviewRepository marks;

	private final AuditEventRepository auditEvents;

	public ReportService(ReviewRepository reviews, ApprovalRepository approvals, RuleRepository rules,
			AssessmentRepository assessments, FindingRepository findings, CorrectionRepository corrections,
			CorrectionItemRepository items, ResponseRepository responses, EvidenceRepository evidence,
			EvidenceReviewRepository marks, AuditEventRepository auditEvents) {
		this.reviews = reviews;
		this.approvals = approvals;
		this.rules = rules;
		this.assessments = assessments;
		this.findings = findings;
		this.corrections = corrections;
		this.items = items;
		this.responses = responses;
		this.evidence = evidence;
		this.marks = marks;
		this.auditEvents = auditEvents;
	}

	/**
	 * Generates the report and records that in the audit history, both or neither. The review keeps its status and
	 * revision. An approved review no longer changes, so no lock is needed.
	 */
	@Transactional
	public String export(long officerId, long reviewId, Format format, ReportText text) {
		Review review = reviews.findByIdAndOfficerId(reviewId, officerId).orElseThrow(RecordMissingException::new);
		if (review.getStatus() != ReviewStatus.APPROVED) {
			throw new ReviewStateException();
		}
		ReviewService.requireMatchingPolicy(review);
		Approval approval = approvals.findByReviewId(reviewId).orElseThrow(ReviewStateException::new);
		Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		ReportData data = read(review, approval, now);
		String report = format == Format.CSV ? ReportCsv.write(data, text) : ReportHtml.write(data, text);
		auditEvents.save(new AuditEvent(review, review.getOfficer(), ActorType.OFFICER, AuditAction.REPORT_EXPORTED,
				now, AuditOutcome.SUCCESS, "Run " + approval.getAssessment().getRunNo() + ". Format "
						+ format.name().toLowerCase(Locale.ROOT) + ", language " + text.language() + "."));
		return report;
	}

	private ReportData read(Review review, Approval approval, Instant now) {
		long reviewId = review.getId();
		Assessment initialRun = assessments.findByReviewIdAndRunNo(reviewId, 1).orElseThrow();
		Map<ControlCode, Finding> initial = byControl(initialRun);
		Map<ControlCode, Finding> approved = byControl(approval.getAssessment());
		List<ReportData.Request> requests = requests(reviewId);
		Map<ControlCode, ReportData.Report> proofs = requests.stream()
			.flatMap(request -> request.replies().stream())
			.filter(reply -> reply.response().getDecision() == ResponseDecision.ACCEPTED)
			.flatMap(reply -> reply.reports().stream())
			// A control that was corrected twice is proven by the later report.
			.collect(Collectors.toMap(ReportData.Report::control, Function.identity(), (first, later) -> later));
		List<ReportData.Control> controls = rules.findByPolicyId(review.getPolicy().getId())
			.stream()
			.sorted(Comparator.comparing(rule -> rule.getControlCode()))
			.map(rule -> new ReportData.Control(rule, initial.get(rule.getControlCode()),
					approved.get(rule.getControlCode()), proofs.get(rule.getControlCode())))
			.toList();
		return new ReportData(review, approval, now, initialRun, controls, requests);
	}

	private Map<ControlCode, Finding> byControl(Assessment run) {
		return findings.findByAssessmentId(run.getId())
			.stream()
			.collect(Collectors.toMap(finding -> finding.getSetting().getRule().getControlCode(),
					Function.identity()));
	}

	/** Reads each kind of record once, whatever the number of requests. */
	private List<ReportData.Request> requests(long reviewId) {
		List<Correction> found = corrections.findByAssessmentReviewIdOrderByAssessmentRunNo(reviewId);
		if (found.isEmpty()) {
			return List.of();
		}
		Map<Long, EvidenceReview> marksByReport = marks
			.findByEvidenceResponseCorrectionAssessmentReviewId(reviewId)
			.stream()
			.collect(Collectors.toMap(EvidenceReview::getId, Function.identity()));
		Map<Long, List<ReportData.Report>> reports = evidence
			.findByResponseCorrectionAssessmentReviewIdOrderByResponseId(reviewId)
			.stream()
			.map(report -> new ReportData.Report(report, marksByReport.get(report.getId())))
			.sorted(Comparator.comparing(ReportData.Report::control))
			.collect(Collectors.groupingBy(report -> report.evidence().getResponse().getId()));
		Map<Long, List<ReportData.Reply>> replies = responses
			.findByCorrectionAssessmentReviewIdOrderByCorrectionAssessmentRunNoAscVersionAsc(reviewId)
			.stream()
			.collect(Collectors.groupingBy(response -> response.getCorrection().getId(),
					Collectors.mapping(response -> reply(response, reports), Collectors.toList())));
		Map<Long, List<CorrectionItem>> requested = items.findByCorrectionAssessmentReviewId(reviewId)
			.stream()
			.sorted(Comparator.comparing(ReportData::controlOf))
			.collect(Collectors.groupingBy(item -> item.getCorrection().getId()));
		return found.stream()
			.map(correction -> new ReportData.Request(correction, requested.get(correction.getId()),
					replies.getOrDefault(correction.getId(), List.of())))
			.toList();
	}

	private static ReportData.Reply reply(Response response, Map<Long, List<ReportData.Report>> reports) {
		return new ReportData.Reply(response, reports.getOrDefault(response.getId(), List.of()));
	}

}
