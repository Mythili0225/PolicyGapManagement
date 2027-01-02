package com.policygapmanagement.service;

import java.util.List;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.CorrectionStatus;
import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.dto.ReviewDetailResponse;
import com.policygapmanagement.dto.ReviewDetailResponse.AcceptedEvidence;
import com.policygapmanagement.dto.ReviewDetailResponse.Request;
import com.policygapmanagement.dto.ReviewDetailResponse.Run;
import com.policygapmanagement.dto.ReviewListResponse;
import com.policygapmanagement.dto.ReviewListResponse.Counts;
import com.policygapmanagement.dto.ReviewListResponse.Item;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.Assignment;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.CorrectionItem;
import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Policy;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.repository.ApprovalRepository;
import com.policygapmanagement.repository.AssessmentRepository;
import com.policygapmanagement.repository.AssignedReview;
import com.policygapmanagement.repository.CorrectionItemRepository;
import com.policygapmanagement.repository.CorrectionRepository;
import com.policygapmanagement.repository.EvidenceRepository;
import com.policygapmanagement.repository.EvidenceReviewRepository;
import com.policygapmanagement.repository.FindingRepository;
import com.policygapmanagement.repository.ResponseRepository;
import com.policygapmanagement.repository.ReviewRepository;
import com.policygapmanagement.repository.RuleRepository;
import com.policygapmanagement.repository.SettingRepository;

/** Reads the reviews assigned to an officer. */
@Service
public class ReviewService {

	private final ReviewRepository reviews;

	private final RuleRepository rules;

	private final SettingRepository settings;

	private final AssessmentRepository assessments;

	private final FindingRepository findings;

	private final CorrectionRepository corrections;

	private final CorrectionItemRepository correctionItems;

	private final ResponseRepository responses;

	private final EvidenceRepository evidence;

	private final EvidenceReviewRepository evidenceReviews;

	private final ApprovalRepository approvals;

	private final ApprovalRules approvalRules;

	private final SimulatedIt it;

	public ReviewService(ReviewRepository reviews, RuleRepository rules, SettingRepository settings,
			AssessmentRepository assessments, FindingRepository findings, CorrectionRepository corrections,
			CorrectionItemRepository correctionItems, ResponseRepository responses, EvidenceRepository evidence,
			EvidenceReviewRepository evidenceReviews, ApprovalRepository approvals, ApprovalRules approvalRules,
			SimulatedIt it) {
		this.reviews = reviews;
		this.rules = rules;
		this.settings = settings;
		this.assessments = assessments;
		this.findings = findings;
		this.corrections = corrections;
		this.correctionItems = correctionItems;
		this.responses = responses;
		this.evidence = evidence;
		this.evidenceReviews = evidenceReviews;
		this.approvals = approvals;
		this.approvalRules = approvalRules;
		this.it = it;
	}

	/** Reviews of one officer with their counts. An empty client or null status matches all. */
	@Transactional(readOnly = true)
	public ReviewListResponse list(long officerId, String clientRef, ReviewStatus status) {
		List<AssignedReview> found = reviews.findAssigned(officerId, StringUtils.hasText(clientRef) ? clientRef : null,
				status);
		return new ReviewListResponse(counts(found), found.stream().map(ReviewService::item).toList());
	}

	/**
	 * Everything recorded for one review. Reads each kind of record once, whatever the number of rows.
	 *
	 * <p>
	 * The statements share one snapshot. Otherwise a change between them could return new details with an old
	 * revision. The commands keep READ COMMITTED, as migration V6 requires.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ReviewDetailResponse detail(long officerId, long reviewId) {
		Review review = reviews.findByIdAndOfficerId(reviewId, officerId).orElseThrow(RecordMissingException::new);
		requireMatchingPolicy(review);
		Assessment run = assessments.findFirstByReviewIdOrderByRunNoDesc(reviewId).orElse(null);
		List<Finding> results = run == null ? List.of() : findings.findByAssessmentId(run.getId());
		Run latestRun = run == null ? null : ReviewDetailResponse.run(run, results);
		Correction correction = corrections.findFirstByAssessmentReviewIdOrderByAssessmentRunNoDesc(reviewId)
			.orElse(null);
		List<Response> history = correction == null ? List.of()
				: responses.findByCorrectionIdOrderByVersionDesc(correction.getId());
		Policy policy = review.getPolicy();
		boolean frozen = review.getConfirmedAt() != null
				|| reviews.findFrozen(policy.getId());
		return ReviewDetailResponse.of(review,
				ReviewDetailResponse.policy(policy, rules.findByPolicyId(policy.getId()), frozen),
				settings.findByReviewId(reviewId), latestRun,
				correction == null ? null : request(review, correction, history),
				history.isEmpty() ? List.of()
						: ReviewDetailResponse.evidence(evidence.findByResponseId(history.getFirst().getId()),
								evidenceReviews.findByEvidenceResponseId(history.getFirst().getId())),
				run == null || run.getRunNo() == 1 ? latestRun : initialRun(reviewId),
				correction == null ? List.of() : acceptedEvidence(reviewId), approvalRules.check(review, run, results),
				review.getStatus() == ReviewStatus.APPROVED ? approvals.findByReviewId(reviewId).orElse(null) : null);
	}

	private Run initialRun(long reviewId) {
		Assessment run = assessments.findByReviewIdAndRunNo(reviewId, 1).orElseThrow();
		return ReviewDetailResponse.run(run, findings.findByAssessmentId(run.getId()));
	}

	private List<AcceptedEvidence> acceptedEvidence(long reviewId) {
		List<Evidence> accepted = evidence
			.findByResponseCorrectionAssessmentReviewIdAndResponseDecisionOrderByResponseId(reviewId,
					ResponseDecision.ACCEPTED);
		return accepted.isEmpty() ? List.of() : ReviewDetailResponse.acceptedEvidence(accepted,
				evidenceReviews.findByEvidenceResponseCorrectionAssessmentReviewId(reviewId));
	}

	private Request request(Review review, Correction correction, List<Response> history) {
		List<CorrectionItem> requested = correctionItems.findByCorrectionId(correction.getId());
		boolean waiting = review.getStatus() == ReviewStatus.IN_PROGRESS
				&& correction.getStatus() == CorrectionStatus.OPEN;
		return ReviewDetailResponse.request(correction, requested, history, waiting ? it.scenarios(requested.stream()
			.map(item -> item.getFinding().getSetting().getRule().getControlCode())
			.toList()) : List.of());
	}

	/** The database checks this when a review is preloaded, but not if someone edits the source rows later. */
	static void requireMatchingPolicy(Review review) {
		Assignment assignment = review.getAssignment();
		Policy policy = review.getPolicy();
		if (!assignment.getClientRef().equals(policy.getClientRef())
				|| !assignment.getProjectRef().equals(policy.getProjectRef())) {
			throw new IllegalStateException(
					"The policy of review " + review.getId() + " is for another client or project");
		}
	}

	/** Counts the rows already read, so the summary can never differ from the list. */
	private static Counts counts(List<AssignedReview> found) {
		Predicate<AssignedReview> approved = review -> review.status() == ReviewStatus.APPROVED;
		return new Counts(devices(found, review -> true), found.stream().filter(approved.negate()).count(),
				devices(found, approved), found.stream().mapToLong(AssignedReview::openGapCount).sum());
	}

	private static long devices(List<AssignedReview> found, Predicate<AssignedReview> condition) {
		return found.stream().filter(condition).map(review -> review.assignment().getDeviceRef()).distinct().count();
	}

	private static Item item(AssignedReview review) {
		Assignment assignment = review.assignment();
		return new Item(review.reviewId(), assignment.getClientRef(), assignment.getProjectRef(),
				assignment.getProjectName(), assignment.getEmployeeRef(), assignment.getEmployeeName(),
				assignment.getDeviceRef(), review.status(), review.passedCount(), ControlCode.values().length,
				review.openGapCount(), review.revision());
	}

}
