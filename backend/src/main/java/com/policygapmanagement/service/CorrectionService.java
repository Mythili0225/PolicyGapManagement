package com.policygapmanagement.service;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.dto.CorrectionRequest;
import com.policygapmanagement.dto.CorrectionResponse;
import com.policygapmanagement.dto.ReviewDetailResponse;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.CorrectionItem;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.exception.InputRejectedException;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.exception.ReviewStateException;
import com.policygapmanagement.repository.AssessmentRepository;
import com.policygapmanagement.repository.AuditEventRepository;
import com.policygapmanagement.repository.CorrectionItemRepository;
import com.policygapmanagement.repository.CorrectionRepository;
import com.policygapmanagement.repository.FindingRepository;
import com.policygapmanagement.repository.ReviewRepository;

/** Requests the correction of all gaps of the latest assessment (A08). */
@Service
public class CorrectionService {

	/** Only the IT team corrects devices (V07). */
	private static final String OWNER_TEAM = "IT";

	private static final int MAX_INSTRUCTIONS = 1000;

	private static final ZoneId JST = ZoneId.of("Asia/Tokyo");

	private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

	/** Line breaks and tabs are part of a normal text. */
	private static final Pattern UNUSABLE = Pattern.compile("[\\p{Cntrl}&&[^\n\t]]");

	private final ReviewRepository reviews;

	private final AssessmentRepository assessments;

	private final FindingRepository findings;

	private final CorrectionRepository corrections;

	private final CorrectionItemRepository items;

	private final AuditEventRepository auditEvents;

	private final SimulatedIt it;

	private final EntityManager entityManager;

	/** The input in the form it is stored. */
	private record Order(LocalDate dueDate, String instructions) {
	}

	public CorrectionService(ReviewRepository reviews, AssessmentRepository assessments, FindingRepository findings,
			CorrectionRepository corrections, CorrectionItemRepository items, AuditEventRepository auditEvents,
			SimulatedIt it, EntityManager entityManager) {
		this.reviews = reviews;
		this.assessments = assessments;
		this.findings = findings;
		this.corrections = corrections;
		this.items = items;
		this.auditEvents = auditEvents;
		this.it = it;
		this.entityManager = entityManager;
	}

	/**
	 * Saves one request with an item for every gap. All or nothing, with one audit event and one new revision.
	 *
	 * <p>
	 * The review stays locked until the end, so a repeated request waits and then finds a new revision.
	 */
	@Transactional
	public CorrectionResponse create(long officerId, long reviewId, String ifMatch, CorrectionRequest request) {
		Review review = reviews.findForUpdate(reviewId, officerId).orElseThrow(RecordMissingException::new);
		RevisionCheck.require(ifMatch, review);
		if (review.getStatus() != ReviewStatus.GAPS_FOUND) {
			throw new ReviewStateException();
		}
		Assessment run = assessments.findFirstByReviewIdOrderByRunNoDesc(reviewId)
			.orElseThrow(ReviewStateException::new);
		List<Finding> gaps = findings.findByAssessmentIdAndOutcome(run.getId(), FindingOutcome.GAP)
			.stream()
			.sorted(Comparator.comparing(CorrectionService::control))
			.toList();
		if (gaps.isEmpty() || corrections.findCurrent(reviewId).isPresent()) {
			throw new ReviewStateException();
		}
		Order order = check(request, run);

		Correction correction = corrections
			.save(new Correction(run, OWNER_TEAM, order.dueDate(), order.instructions()));
		List<CorrectionItem> requested = items.saveAll(gaps.stream()
			.map(gap -> new CorrectionItem(correction, gap, gap.getSetting().getRule().getTargetValue()))
			.toList());
		review.changeStatus(ReviewStatus.IN_PROGRESS);
		auditEvents.save(new AuditEvent(review, review.getOfficer(), ActorType.OFFICER, AuditAction.CORRECTION_CREATED,
				Instant.now().truncatedTo(ChronoUnit.MILLIS), AuditOutcome.SUCCESS,
				"Request " + correction.getId() + " for run " + run.getRunNo() + ", due " + order.dueDate()
						+ ". Gaps: "
						+ gaps.stream().map(gap -> control(gap).name()).collect(Collectors.joining(", ")) + "."));
		// Writes everything now, so the answer contains the new revision.
		entityManager.flush();
		return new CorrectionResponse(review.getId(), review.getStatus(), review.getRevision(), correction.getId(),
				ReviewDetailResponse.request(correction, requested, List.of(),
						it.scenarios(gaps.stream().map(CorrectionService::control).toList())));
	}

	private static ControlCode control(Finding finding) {
		return finding.getSetting().getRule().getControlCode();
	}

	private static Order check(CorrectionRequest request, Assessment run) {
		List<String> rejected = new ArrayList<>();
		if (!run.getId().equals(request.runId())) {
			rejected.add("runId");
		}
		if (!OWNER_TEAM.equals(request.ownerTeam())) {
			rejected.add("ownerTeam");
		}
		LocalDate dueDate = date(request.dueDate());
		if (dueDate == null || dueDate.isBefore(LocalDate.now(JST))) {
			rejected.add("dueDate");
		}
		String instructions = request.instructions() == null ? ""
				: request.instructions().replace("\r\n", "\n").strip();
		if (instructions.isEmpty() || instructions.codePointCount(0, instructions.length()) > MAX_INSTRUCTIONS
				|| UNUSABLE.matcher(instructions).find()) {
			rejected.add("instructions");
		}
		if (!rejected.isEmpty()) {
			throw new InputRejectedException(rejected);
		}
		return new Order(dueDate, instructions);
	}

	/** Null if it is missing or no such day exists. */
	private static LocalDate date(String text) {
		if (text == null || !DATE.matcher(text).matches()) {
			return null;
		}
		try {
			return LocalDate.parse(text);
		}
		catch (DateTimeException ex) {
			return null;
		}
	}

}
