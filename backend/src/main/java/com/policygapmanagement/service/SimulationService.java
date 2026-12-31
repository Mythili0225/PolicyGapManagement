package com.policygapmanagement.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.CorrectionStatus;
import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.common.SimulationScenario;
import com.policygapmanagement.dto.ReviewDetailResponse;
import com.policygapmanagement.dto.SimulationRequest;
import com.policygapmanagement.dto.SimulationResponse;
import com.policygapmanagement.entity.Assignment;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.CorrectionItem;
import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.entity.Rule;
import com.policygapmanagement.exception.EvidenceRejectedException;
import com.policygapmanagement.exception.InputRejectedException;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.exception.ReviewStateException;
import com.policygapmanagement.exception.StorageUnavailableException;
import com.policygapmanagement.repository.AuditEventRepository;
import com.policygapmanagement.repository.CorrectionItemRepository;
import com.policygapmanagement.repository.CorrectionRepository;
import com.policygapmanagement.repository.EvidenceRepository;
import com.policygapmanagement.repository.ResponseRepository;
import com.policygapmanagement.repository.ReviewRepository;
import com.policygapmanagement.service.SimulatedIt.Requested;

/**
 * Adds a simulated IT response to an open correction request (A09).
 *
 * <p>
 * The report files cannot take part in the database transaction. They are stored first, so a saved response never
 * lacks a file. If saving then fails, {@link EvidenceCleanup} removes them again.
 */
@Service
public class SimulationService {

	private final ReviewRepository reviews;

	private final CorrectionRepository corrections;

	private final CorrectionItemRepository items;

	private final ResponseRepository responses;

	private final EvidenceRepository evidence;

	private final AuditEventRepository auditEvents;

	private final SimulatedIt it;

	private final TestReportPdf pdf;

	private final EvidenceStorage storage;

	private final EvidenceCleanup cleanup;

	private final EntityManager entityManager;

	private final TransactionTemplate transaction;

	/** A checked report with its file and the private name of that file. */
	private record Prepared(TestReport report, String key, byte[] file) {
	}

	/** An open request that waits for a response. */
	private record Waiting(Review review, Correction correction, List<CorrectionItem> items, List<Response> earlier) {

		int nextVersion() {
			return earlier.isEmpty() ? 1 : earlier.getFirst().getVersion() + 1;
		}

	}

	public SimulationService(ReviewRepository reviews, CorrectionRepository corrections, CorrectionItemRepository items,
			ResponseRepository responses, EvidenceRepository evidence, AuditEventRepository auditEvents, SimulatedIt it,
			TestReportPdf pdf, EvidenceStorage storage, EvidenceCleanup cleanup, EntityManager entityManager,
			PlatformTransactionManager transactions) {
		this.reviews = reviews;
		this.corrections = corrections;
		this.items = items;
		this.responses = responses;
		this.evidence = evidence;
		this.auditEvents = auditEvents;
		this.it = it;
		this.pdf = pdf;
		this.storage = storage;
		this.cleanup = cleanup;
		this.entityManager = entityManager;
		this.transaction = new TransactionTemplate(transactions);
	}

	/**
	 * Checks the request twice: before any file is stored, and again with the review locked. In between, no
	 * transaction is open, so slow storage never blocks the database.
	 */
	public SimulationResponse simulate(long officerId, long correctionId, String ifMatch, SimulationRequest request) {
		if (!it.isEnabled()) {
			throw new AccessDeniedException("The simulated IT response is turned off");
		}
		Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		List<Prepared> prepared = transaction
			.execute(status -> prepare(find(officerId, correctionId, ifMatch), request, now));
		List<String> keys = prepared.stream().map(Prepared::key).toList();
		try {
			prepared.forEach(report -> storage.store(report.key(), report.file()));
		}
		catch (StorageUnavailableException ex) {
			// Removing files would fail as well now, so that is left to the next scheduled run.
			cleanup.discard(keys);
			throw ex;
		}
		try {
			return transaction.execute(
					status -> save(find(officerId, correctionId, ifMatch), request.scenario(), prepared, now));
		}
		catch (RuntimeException ex) {
			cleanup.discard(keys);
			cleanup.run();
			throw ex;
		}
	}

	private Waiting find(long officerId, long correctionId, String ifMatch) {
		Correction correction = corrections.findByIdAndAssessmentReviewOfficerId(correctionId, officerId)
			.orElseThrow(RecordMissingException::new);
		long reviewId = correction.getAssessment().getReview().getId();
		Review review = reviews.findForUpdate(reviewId, officerId).orElseThrow(RecordMissingException::new);
		RevisionCheck.require(ifMatch, review);
		if (review.getStatus() != ReviewStatus.IN_PROGRESS || correction.getStatus() != CorrectionStatus.OPEN
				|| corrections.findCurrent(reviewId).filter(correction::equals).isEmpty()) {
			throw new ReviewStateException();
		}
		return new Waiting(review, correction,
				items.findByCorrectionId(correctionId)
					.stream()
					.sorted(Comparator.comparing(SimulationService::control))
					.toList(),
				responses.findByCorrectionIdOrderByVersionDesc(correctionId));
	}

	private List<Prepared> prepare(Waiting waiting, SimulationRequest request, Instant now) {
		List<ControlCode> controls = waiting.items().stream().map(SimulationService::control).toList();
		SimulationScenario scenario = it.scenarios(controls)
			.stream()
			.filter(known -> known.name().equals(request.scenario()))
			.findFirst()
			.orElseThrow(() -> new InputRejectedException(List.of("scenario")));
		String deviceRef = waiting.review().getAssignment().getDeviceRef();
		List<TestReport> reports = it.test(scenario, deviceRef,
				waiting.items()
					.stream()
					.map(item -> new Requested(item.getId(), control(item), item.getRequestedValue()))
					.toList(),
				now);
		check(reports, waiting.items(), deviceRef, scenario, now);

		Map<Long, CorrectionItem> byId = waiting.items()
			.stream()
			.collect(Collectors.toMap(CorrectionItem::getId, Function.identity()));
		return reports.stream()
			.map(report -> new Prepared(report, key(waiting, report),
					pdf.write(subject(waiting, byId.get(report.itemId())), report)))
			.toList();
	}

	/**
	 * Refuses the whole response unless it has one usable report of the assigned device for each correction. Only
	 * the scenario {@code WRONG_DEVICE} may add a single report of its known other device. That response waits for
	 * the officer like any other, but A13 never accepts it.
	 */
	private static void check(List<TestReport> reports, List<CorrectionItem> requested, String deviceRef,
			SimulationScenario scenario, Instant now) {
		boolean mayBeWrong = scenario == SimulationScenario.WRONG_DEVICE;
		Map<Long, ControlCode> open = requested.stream()
			.collect(Collectors.toMap(CorrectionItem::getId, SimulationService::control));
		for (TestReport report : reports) {
			if (open.remove(report.itemId()) != report.control()) {
				throw new EvidenceRejectedException("A report answers no open correction");
			}
			if (mayBeWrong && SimulatedIt.OTHER_DEVICE.equals(report.deviceRef())) {
				mayBeWrong = false;
			}
			else if (!deviceRef.equals(report.deviceRef())) {
				throw new EvidenceRejectedException("The " + report.control() + " report is for another device");
			}
			if (report.testedAt().isAfter(now) || !report.control().allowsObservation(report.observedValue())) {
				throw new EvidenceRejectedException("The " + report.control() + " report has an invalid time or value");
			}
		}
		if (!open.isEmpty()) {
			throw new EvidenceRejectedException("No report for " + open.values());
		}
	}

	/** Unique, so a file never replaces an earlier one. */
	private static String key(Waiting waiting, TestReport report) {
		return "reviews/" + waiting.review().getId() + "/requests/" + waiting.correction().getId() + "/v"
				+ waiting.nextVersion() + "/item-" + report.itemId() + "-" + UUID.randomUUID() + ".pdf";
	}

	private static TestReportPdf.Subject subject(Waiting waiting, CorrectionItem item) {
		Assignment assignment = waiting.review().getAssignment();
		Rule rule = item.getFinding().getSetting().getRule();
		return new TestReportPdf.Subject(
				"CA-" + waiting.correction().getId() + " v" + waiting.nextVersion() + " " + rule.getControlCode(),
				assignment.getClientRef(), assignment.getProjectName(), waiting.review().getPolicy().getVersion(),
				rule.getClause(), item.getFinding().getEffectiveValue(), rule.getOperator(), item.getRequestedValue());
	}

	private SimulationResponse save(Waiting waiting, String scenario, List<Prepared> prepared, Instant now) {
		Review review = waiting.review();
		Response response = responses.save(new Response(waiting.correction(), waiting.nextVersion(), now));
		Map<Long, CorrectionItem> byId = waiting.items()
			.stream()
			.collect(Collectors.toMap(CorrectionItem::getId, Function.identity()));
		List<Evidence> reports = evidence.saveAll(prepared.stream().map(entry -> {
			TestReport report = entry.report();
			return new Evidence(response, byId.get(report.itemId()), report.deviceRef(), both(report.tester()),
					report.testedAt(), both(report.source()) + ": " + both(report.procedure()), report.observedValue(),
					both(report.result()), entry.key());
		}).toList());
		// New reports have no review marks. Those of earlier versions stay with their own reports.
		review.changeStatus(ReviewStatus.REVIEW_EVIDENCE);
		auditEvents.save(new AuditEvent(review, review.getOfficer(), ActorType.SIMULATED_IT,
				AuditAction.RESPONSE_SIMULATED, now, AuditOutcome.SUCCESS,
				"Request " + waiting.correction().getId() + ", response version " + response.getVersion()
						+ ", scenario " + scenario + ". Simulated reports: "
						+ reports.stream()
							.map(report -> report.getId() + " " + control(report.getItem()))
							.collect(Collectors.joining(", "))
						+ "."));
		// Writes everything now, so the answer contains the new revision.
		entityManager.flush();

		List<Response> history = new ArrayList<>(waiting.earlier());
		history.addFirst(response);
		return new SimulationResponse(review.getId(), review.getStatus(), review.getRevision(), response.getId(),
				response.getVersion(), reports.stream().map(Evidence::getId).toList(),
				ReviewDetailResponse.request(waiting.correction(), waiting.items(), history, List.of()),
				ReviewDetailResponse.evidence(reports, List.of()));
	}

	private static ControlCode control(CorrectionItem item) {
		Finding finding = item.getFinding();
		return finding.getSetting().getRule().getControlCode();
	}

	/** The columns hold one text, so it contains both languages. */
	private static String both(LocalizedName text) {
		return text.en() + " / " + text.ja();
	}

}
