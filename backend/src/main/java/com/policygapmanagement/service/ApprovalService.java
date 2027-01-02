package com.policygapmanagement.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.ApprovalCheck;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.dto.ApprovalRequest;
import com.policygapmanagement.dto.ApprovalResponse;
import com.policygapmanagement.entity.Approval;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.exception.ReviewStateException;
import com.policygapmanagement.repository.ApprovalRepository;
import com.policygapmanagement.repository.AssessmentRepository;
import com.policygapmanagement.repository.AuditEventRepository;
import com.policygapmanagement.repository.FindingRepository;
import com.policygapmanagement.repository.ReviewRepository;

/** Records the officer's final decision (A14). It documents the review and grants no access to anything. */
@Service
public class ApprovalService {

	private static final Logger log = LoggerFactory.getLogger(ApprovalService.class);

	private final ReviewRepository reviews;

	private final AssessmentRepository assessments;

	private final FindingRepository findings;

	private final ApprovalRepository approvals;

	private final AuditEventRepository auditEvents;

	private final ApprovalRules rules;

	private final EntityManager entityManager;

	public ApprovalService(ReviewRepository reviews, AssessmentRepository assessments, FindingRepository findings,
			ApprovalRepository approvals, AuditEventRepository auditEvents, ApprovalRules rules,
			EntityManager entityManager) {
		this.reviews = reviews;
		this.assessments = assessments;
		this.findings = findings;
		this.approvals = approvals;
		this.auditEvents = auditEvents;
		this.rules = rules;
		this.entityManager = entityManager;
	}

	/**
	 * Approves the latest assessment, once and for good. The review is locked first, so a second approval waits and
	 * then finds a new revision. A refused approval changes nothing (V10).
	 */
	@Transactional
	public ApprovalResponse approve(long officerId, long reviewId, String ifMatch, ApprovalRequest request) {
		Review review = reviews.findForUpdate(reviewId, officerId).orElseThrow(RecordMissingException::new);
		RevisionCheck.require(ifMatch, review);
		if (review.getStatus() != ReviewStatus.READY_FOR_APPROVAL || !Boolean.TRUE.equals(request.confirmed())) {
			throw new ReviewStateException();
		}
		// An assessment that is not the latest any more must not be approved.
		Assessment run = assessments.findFirstByReviewIdOrderByRunNoDesc(reviewId)
			.filter(latest -> latest.getId().equals(request.runId()))
			.orElseThrow(ReviewStateException::new);
		List<Finding> results = findings.findByAssessmentId(run.getId());
		requireAllChecks(review, run, results);

		Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		approvals.save(new Approval(review, run, review.getOfficer(), now));
		review.changeStatus(ReviewStatus.APPROVED);
		auditEvents.save(new AuditEvent(review, review.getOfficer(), ActorType.OFFICER, AuditAction.APPROVED, now,
				AuditOutcome.SUCCESS, "Run " + run.getRunNo() + ". " + run.getPassedCount() + " of "
						+ results.size() + " passed."));
		entityManager.flush();
		return new ApprovalResponse(reviewId, review.getStatus(), review.getRevision(), run.getId(),
				review.getOfficer().getOfficerName(), now);
	}

	private void requireAllChecks(Review review, Assessment run, List<Finding> results) {
		List<ApprovalCheck> failed = rules.check(review, run, results)
			.entrySet()
			.stream()
			.filter(check -> !check.getValue())
			.map(Map.Entry::getKey)
			.toList();
		if (!failed.isEmpty()) {
			log.warn("Approval of review {} refused: {}", review.getId(), failed);
			throw new ReviewStateException();
		}
	}

}
