package com.policygapmanagement.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.CorrectionStatus;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.dto.AcceptanceResponse;
import com.policygapmanagement.dto.EvidenceMarkRequest;
import com.policygapmanagement.dto.EvidenceMarkResponse;
import com.policygapmanagement.dto.ReturnRequest;
import com.policygapmanagement.dto.ReturnResponse;
import com.policygapmanagement.dto.ReviewDetailResponse;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.CorrectionItem;
import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.entity.EvidenceReview;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.exception.EvidenceRejectedException;
import com.policygapmanagement.exception.InputRejectedException;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.exception.ReviewStateException;
import com.policygapmanagement.repository.AuditEventRepository;
import com.policygapmanagement.repository.CorrectionItemRepository;
import com.policygapmanagement.repository.CorrectionRepository;
import com.policygapmanagement.repository.EvidenceRepository;
import com.policygapmanagement.repository.EvidenceReviewRepository;
import com.policygapmanagement.repository.FindingRepository;
import com.policygapmanagement.repository.ResponseRepository;
import com.policygapmanagement.repository.ReviewRepository;

/**
 * Lets the officer read the test reports of an IT response, mark them as reviewed, and return or accept the
 * response (A10 to A13).
 *
 * <p>
 * Every command locks the review first and loads the rest afterwards. A second decision waits, and then finds a new
 * revision.
 */
@Service
public class EvidenceService {

	private static final Logger log = LoggerFactory.getLogger(EvidenceService.class);

	private static final int MAX_REASON = 500;

	private final ReviewRepository reviews;

	private final CorrectionRepository corrections;

	private final CorrectionItemRepository items;

	private final ResponseRepository responses;

	private final EvidenceRepository evidence;

	private final EvidenceReviewRepository marks;

	private final FindingRepository findings;

	private final AuditEventRepository auditEvents;

	private final AssessmentService assessments;

	private final SimulatedIt it;

	private final EvidenceStorage storage;

	private final EntityManager entityManager;

	/** The latest response, which waits for a decision. */
	private record Pending(Review review, Correction correction, Response response, List<Response> history) {
	}

	public EvidenceService(ReviewRepository reviews, CorrectionRepository corrections, CorrectionItemRepository items,
			ResponseRepository responses, EvidenceRepository evidence, EvidenceReviewRepository marks,
			FindingRepository findings, AuditEventRepository auditEvents, AssessmentService assessments,
			SimulatedIt it, EvidenceStorage storage, EntityManager entityManager) {
		this.reviews = reviews;
		this.corrections = corrections;
		this.items = items;
		this.responses = responses;
		this.evidence = evidence;
		this.marks = marks;
		this.findings = findings;
		this.auditEvents = auditEvents;
		this.assessments = assessments;
		this.it = it;
		this.storage = storage;
		this.entityManager = entityManager;
	}

	/**
	 * The file of a report of any version. Reading it marks nothing. No transaction is open while the storage
	 * answers.
	 */
	public byte[] read(long officerId, long evidenceId) {
		Evidence report = evidence.findByIdAndResponseCorrectionAssessmentReviewOfficerId(evidenceId, officerId)
			.orElseThrow(RecordMissingException::new);
		return storage.read(report.getBlobKey()).orElseThrow(() -> {
			log.error("The file of evidence {} is missing", evidenceId);
			return new RecordMissingException();
		});
	}

	/**
	 * Records that the officer opened a report, or reviewed it after that. This is an acknowledgement and not a
	 * verdict, so a report with a problem can be marked as well.
	 */
	@Transactional
	public EvidenceMarkResponse mark(long officerId, long evidenceId, String ifMatch, EvidenceMarkRequest request) {
		long reviewId = evidence.findReviewId(evidenceId, officerId).orElseThrow(RecordMissingException::new);
		Review review = lock(officerId, reviewId, ifMatch);
		Evidence report = evidence.findByIdAndResponseCorrectionAssessmentReviewOfficerId(evidenceId, officerId)
			.orElseThrow(RecordMissingException::new);
		Pending pending = pending(review, report.getResponse().getId());
		boolean opening = "OPEN".equals(request.action());
		if (!opening && !"REVIEW".equals(request.action())) {
			throw new InputRejectedException(List.of("action"));
		}
		Instant now = now();
		EvidenceReview mark = marks.findById(evidenceId).orElse(null);
		if (mark != null && !isOf(mark, review)) {
			throw new EvidenceRejectedException("Another officer opened report " + evidenceId);
		}
		if (opening) {
			if (mark != null) {
				throw new ReviewStateException();
			}
			mark = marks.save(new EvidenceReview(report, review.getOfficer(), now));
		}
		else if (mark == null) {
			throw new EvidenceRejectedException("Report " + evidenceId + " has not been opened");
		}
		else if (mark.getReviewedAt() != null) {
			throw new ReviewStateException();
		}
		else {
			mark.markReviewed(now);
		}
		// Nothing on the review changes, but older copies must still become outdated.
		entityManager.lock(review, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
		audit(review, opening ? AuditAction.OPENED : AuditAction.REVIEWED, now,
				describe(pending) + ", report " + evidenceId + " " + control(report.getItem()) + ".");
		entityManager.flush();
		return new EvidenceMarkResponse(reviewId, review.getRevision(), evidenceId, mark.getOpenedAt(),
				mark.getReviewedAt());
	}

	/**
	 * Sends the response back with a reason. The request stays open for a new version. The returned one keeps its
	 * reports and marks. Reports may be unread or unusable, which is why they are returned.
	 */
	@Transactional
	public ReturnResponse returnToIt(long officerId, long responseId, String ifMatch, ReturnRequest request) {
		Pending pending = decide(officerId, responseId, ifMatch);
		String reason = OfficerText.clean(request.reason(), MAX_REASON);
		if (reason == null) {
			throw new InputRejectedException(List.of("reason"));
		}
		Review review = pending.review();
		pending.response().returnToIt(reason);
		review.changeStatus(ReviewStatus.IN_PROGRESS);
		audit(review, AuditAction.RETURNED, now(), describe(pending) + ". Reason: " + reason);
		entityManager.flush();
		List<CorrectionItem> requested = items.findByCorrectionId(pending.correction().getId());
		return new ReturnResponse(review.getId(), review.getStatus(), review.getRevision(), responseId,
				pending.response().getVersion(), ReviewDetailResponse.request(pending.correction(), requested,
						pending.history(), it.scenarios(requested.stream().map(EvidenceService::control).toList())));
	}

	/**
	 * Accepts the complete response and compares all five controls again. The corrected ones use the values of the
	 * reports, the others keep the value of the previous run. A gap can remain. Nothing is approved here.
	 */
	@Transactional
	public AcceptanceResponse accept(long officerId, long responseId, String ifMatch) {
		Pending pending = decide(officerId, responseId, ifMatch);
		Review review = pending.review();
		Correction correction = pending.correction();
		Instant now = now();
		List<CorrectionItem> requested = items.findByCorrectionId(correction.getId());
		List<Finding> previous = findings.findByAssessmentId(correction.getAssessment().getId());
		List<Evidence> reports = evidence.findByResponseId(responseId)
			.stream()
			.sorted(Comparator.comparing(report -> control(report.getItem())))
			.toList();
		requireCompleteRequest(previous, requested);
		requireUsable(pending, requested, reports, now);
		requireReviewed(review, responseId, reports);

		Map<ControlCode, AssessmentService.Observation> observations = new EnumMap<>(ControlCode.class);
		previous.forEach(finding -> observations.put(control(finding),
				new AssessmentService.Observation(finding.getSetting(), finding.getEffectiveValue())));
		reports.forEach(report -> observations.put(control(report.getItem()), new AssessmentService.Observation(
				report.getItem().getFinding().getSetting(), report.getObservedValue())));

		pending.response().accept();
		correction.close();
		audit(review, AuditAction.ACCEPTED, now,
				describe(pending) + ". Accepted reports: "
						+ reports.stream()
							.map(report -> report.getId() + " " + control(report.getItem()))
							.collect(Collectors.joining(", "))
						+ ".");
		ReviewDetailResponse.Run run = assessments.saveRun(review, pending.response(),
				correction.getAssessment().getRunNo() + 1, observations, now);
		entityManager.flush();
		return new AcceptanceResponse(review.getId(), review.getStatus(), review.getRevision(), run.runId(),
				run.passedCount(), run,
				ReviewDetailResponse.request(correction, requested, pending.history(), List.of()));
	}

	private Pending decide(long officerId, long responseId, String ifMatch) {
		long reviewId = responses.findReviewId(responseId, officerId).orElseThrow(RecordMissingException::new);
		return pending(lock(officerId, reviewId, ifMatch), responseId);
	}

	private Review lock(long officerId, long reviewId, String ifMatch) {
		Review review = reviews.findForUpdate(reviewId, officerId).orElseThrow(RecordMissingException::new);
		RevisionCheck.require(ifMatch, review);
		return review;
	}

	/** Refuses decided and replaced responses, and those to an earlier request. */
	private Pending pending(Review review, long responseId) {
		Correction correction = corrections.findCurrent(review.getId()).orElseThrow(ReviewStateException::new);
		List<Response> history = responses.findByCorrectionIdOrderByVersionDesc(correction.getId());
		if (review.getStatus() != ReviewStatus.REVIEW_EVIDENCE || correction.getStatus() != CorrectionStatus.OPEN
				|| history.isEmpty() || history.getFirst().getId() != responseId
				|| history.getFirst().getDecision() != ResponseDecision.PENDING) {
			throw new ReviewStateException();
		}
		return new Pending(review, correction, history.getFirst(), history);
	}

	/** The request has to cover exactly the gaps of its run. */
	private static void requireCompleteRequest(List<Finding> previous, List<CorrectionItem> requested) {
		List<Long> gaps = previous.stream()
			.filter(finding -> finding.getOutcome() != FindingOutcome.PASS)
			.map(Finding::getId)
			.sorted()
			.toList();
		if (!gaps.equals(requested.stream().map(item -> item.getFinding().getId()).sorted().toList())) {
			throw new EvidenceRejectedException("The request does not cover every gap");
		}
	}

	/** One report of the assigned device for each correction, with everything a report needs (V08). */
	private static void requireUsable(Pending pending, List<CorrectionItem> requested, List<Evidence> reports,
			Instant now) {
		String deviceRef = pending.review().getAssignment().getDeviceRef();
		Map<Long, CorrectionItem> open = new HashMap<>(
				requested.stream().collect(Collectors.toMap(CorrectionItem::getId, Function.identity())));
		for (Evidence report : reports) {
			if (open.remove(report.getItem().getId()) == null) {
				throw new EvidenceRejectedException("Report " + report.getId() + " answers no open correction");
			}
			if (!deviceRef.equals(report.getDeviceRef())) {
				throw new EvidenceRejectedException("Report " + report.getId() + " is for another device");
			}
			if (!StringUtils.hasText(report.getTester()) || !StringUtils.hasText(report.getProcedure())
					|| !StringUtils.hasText(report.getResult()) || report.getTestedAt().isAfter(now)
					|| !control(report.getItem()).allowsObservation(report.getObservedValue())) {
				throw new EvidenceRejectedException("Report " + report.getId() + " is incomplete or invalid");
			}
		}
		if (!open.isEmpty()) {
			throw new EvidenceRejectedException("No report for corrections " + open.keySet());
		}
	}

	private void requireReviewed(Review review, long responseId, List<Evidence> reports) {
		List<Long> reviewed = marks.findByEvidenceResponseId(responseId)
			.stream()
			.filter(mark -> mark.getReviewedAt() != null && isOf(mark, review))
			.map(EvidenceReview::getId)
			.toList();
		for (Evidence report : reports) {
			if (!reviewed.contains(report.getId())) {
				throw new EvidenceRejectedException("Report " + report.getId() + " has not been reviewed");
			}
		}
	}

	private static boolean isOf(EvidenceReview mark, Review review) {
		return mark.getOfficer().getId().equals(review.getOfficer().getId());
	}

	private static ControlCode control(CorrectionItem item) {
		return control(item.getFinding());
	}

	private static ControlCode control(Finding finding) {
		return finding.getSetting().getRule().getControlCode();
	}

	private static String describe(Pending pending) {
		return "Request " + pending.correction().getId() + ", response version " + pending.response().getVersion();
	}

	private void audit(Review review, AuditAction action, Instant now, String detail) {
		auditEvents.save(new AuditEvent(review, review.getOfficer(), ActorType.OFFICER, action, now,
				AuditOutcome.SUCCESS, detail));
	}

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MILLIS);
	}

}
