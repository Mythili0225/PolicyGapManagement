package com.policygapmanagement.service;

import java.math.BigInteger;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ComparisonOperator;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.dto.AssessmentRequest;
import com.policygapmanagement.dto.AssessmentResponse;
import com.policygapmanagement.dto.ReviewDetailResponse;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.Assignment;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Policy;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.entity.Rule;
import com.policygapmanagement.entity.Setting;
import com.policygapmanagement.exception.InputRejectedException;
import com.policygapmanagement.exception.PolicyRejectedException;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.exception.ReviewStateException;
import com.policygapmanagement.repository.AssessmentRepository;
import com.policygapmanagement.repository.AuditEventRepository;
import com.policygapmanagement.repository.FindingRepository;
import com.policygapmanagement.repository.ReviewRepository;
import com.policygapmanagement.repository.RuleRepository;
import com.policygapmanagement.repository.SettingRepository;

/** Records the settings IT reported for a device and compares them with the confirmed requirements (A07). */
@Service
public class AssessmentService {

	private static final Set<ReviewStatus> ASSESSABLE = EnumSet.of(ReviewStatus.READY_TO_ASSESS,
			ReviewStatus.EVIDENCE_NEEDED);

	/** What the columns can hold. Whether a value makes sense is a separate question. */
	private static final Pattern SOURCE = Pattern.compile("\\P{Cntrl}{1,120}");

	private static final Pattern VALUE = Pattern.compile("\\P{Cntrl}{1,64}");

	private final ReviewRepository reviews;

	private final RuleRepository rules;

	private final SettingRepository settings;

	private final AssessmentRepository assessments;

	private final FindingRepository findings;

	private final AuditEventRepository auditEvents;

	private final EntityManager entityManager;

	/** The report of IT in the form it is stored. Null stands for anything missing. */
	private record Report(String source, Instant observedAt, Map<ControlCode, String> values) {
	}

	/** What a run compares for a control: the value IT reported first, or the one of an accepted correction. */
	public record Observation(Setting setting, String value) {
	}

	public AssessmentService(ReviewRepository reviews, RuleRepository rules, SettingRepository settings,
			AssessmentRepository assessments, FindingRepository findings, AuditEventRepository auditEvents,
			EntityManager entityManager) {
		this.reviews = reviews;
		this.rules = rules;
		this.settings = settings;
		this.assessments = assessments;
		this.findings = findings;
		this.auditEvents = auditEvents;
		this.entityManager = entityManager;
	}

	/**
	 * Saves the report. If every setting can be verified, also saves the assessment with its five findings.
	 * Otherwise the report stays a draft. All or nothing, with one audit event and one new revision.
	 *
	 * <p>
	 * The review stays locked until the end, so a repeated request waits and then finds a new revision.
	 */
	@Transactional
	public AssessmentResponse run(long officerId, long reviewId, String ifMatch, AssessmentRequest request) {
		Review review = reviews.findForUpdate(reviewId, officerId).orElseThrow(RecordMissingException::new);
		RevisionCheck.require(ifMatch, review);
		// Later runs come from accepted corrections (A13). The settings of a run never change.
		if (!ASSESSABLE.contains(review.getStatus()) || review.getConfirmedAt() == null
				|| assessments.findFirstByReviewIdOrderByRunNoDesc(reviewId).isPresent()) {
			throw new ReviewStateException();
		}
		Map<ControlCode, Rule> required = requirements(review);
		Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		Report report = normalize(request, now);

		Map<ControlCode, Setting> recorded = record(review, required, report);
		return recorded.values().stream().allMatch(Setting::isVerified) ? complete(review, recorded, now)
				: saveDraft(review, report, recorded.values(), now);
	}

	/** The five confirmed rules, if they belong to the client and project of the assignment. */
	private Map<ControlCode, Rule> requirements(Review review) {
		Assignment assignment = review.getAssignment();
		Policy policy = review.getPolicy();
		if (!assignment.getClientRef().equals(policy.getClientRef())
				|| !assignment.getProjectRef().equals(policy.getProjectRef())) {
			throw new PolicyRejectedException(List.of("version"));
		}
		Map<ControlCode, Rule> required = new EnumMap<>(ControlCode.class);
		rules.findByPolicyId(policy.getId()).forEach(rule -> required.put(rule.getControlCode(), rule));
		List<String> missing = EnumSet.allOf(ControlCode.class)
			.stream()
			.filter(control -> !required.containsKey(control))
			.map(ControlCode::name)
			.toList();
		if (!missing.isEmpty()) {
			throw new PolicyRejectedException(missing);
		}
		return required;
	}

	/**
	 * Blank becomes missing, and nothing is filled in. A report from the future is refused, and so is anything
	 * that cannot be stored as it was entered.
	 */
	private static Report normalize(AssessmentRequest request, Instant now) {
		List<String> rejected = new ArrayList<>();
		String source = text(request.source());
		if (source != null && !SOURCE.matcher(source).matches()) {
			rejected.add("source");
		}
		Instant observedAt = null;
		String time = text(request.observedAt());
		if (time != null) {
			try {
				OffsetDateTime reported = OffsetDateTime.parse(time);
				observedAt = reported.toInstant().truncatedTo(ChronoUnit.MILLIS);
				if (observedAt.isAfter(now) || reported.getYear() < 1) {
					rejected.add("observedAt");
				}
			}
			catch (DateTimeException ex) {
				rejected.add("observedAt");
			}
		}
		Map<ControlCode, String> values = new EnumMap<>(ControlCode.class);
		for (ControlCode control : ControlCode.values()) {
			String value = request.values() == null ? null : text(request.values().get(control));
			if (value != null && !VALUE.matcher(value).matches()) {
				rejected.add(control.name());
			}
			values.put(control, value);
		}
		if (!rejected.isEmpty()) {
			throw new InputRejectedException(rejected);
		}
		return new Report(source, observedAt, values);
	}

	private static String text(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	/** Replaces an earlier draft. */
	private Map<ControlCode, Setting> record(Review review, Map<ControlCode, Rule> required, Report report) {
		Map<ControlCode, Setting> recorded = new EnumMap<>(ControlCode.class);
		settings.findByReviewId(review.getId())
			.forEach(setting -> recorded.put(setting.getRule().getControlCode(), setting));
		required.forEach((control, rule) -> recorded.computeIfAbsent(control, missing -> new Setting(review, rule))
			.record(report.values().get(control), report.source(), report.observedAt()));
		settings.saveAll(recorded.values());
		// The database refuses changes to a setting once a finding refers to it.
		entityManager.flush();
		return recorded;
	}

	private AssessmentResponse saveDraft(Review review, Report report, Collection<Setting> recorded, Instant now) {
		List<String> fields = new ArrayList<>();
		if (report.source() == null) {
			fields.add("source");
		}
		if (report.observedAt() == null) {
			fields.add("observedAt");
		}
		report.values().forEach((control, value) -> {
			if (!control.allowsObservation(value)) {
				fields.add(control.name());
			}
		});
		if (review.getStatus() == ReviewStatus.EVIDENCE_NEEDED) {
			// Nothing on the review changes, but older copies must still become outdated.
			entityManager.lock(review, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
		}
		else {
			review.changeStatus(ReviewStatus.EVIDENCE_NEEDED);
		}
		audit(review, AuditAction.DRAFT_SAVED, AuditOutcome.INCOMPLETE, now,
				"Unverified: " + String.join(", ", fields) + ".");
		// Writes everything now, so the answer contains the new revision.
		entityManager.flush();
		return new AssessmentResponse.Draft(review.getId(), review.getStatus(), review.getRevision(), fields,
				ReviewDetailResponse.settings(recorded));
	}

	private AssessmentResponse complete(Review review, Map<ControlCode, Setting> recorded, Instant now) {
		Map<ControlCode, Observation> observations = new EnumMap<>(ControlCode.class);
		recorded.forEach((control, setting) -> observations.put(control,
				new Observation(setting, setting.getObservedValue())));
		ReviewDetailResponse.Run run = saveRun(review, null, 1, observations, now);
		entityManager.flush();
		return new AssessmentResponse.Completed(review.getId(), review.getStatus(), review.getRevision(), run.runId(),
				run.runNo(), run.assessedAt(), run.passedCount(), run.requiredCount(), run.findings(),
				ReviewDetailResponse.settings(recorded.values()));
	}

	/**
	 * Compares all five controls and saves the result as a new run, with the next status and an audit event. The
	 * caller has locked and checked the review, and flushes. Also used when a correction is accepted (A13).
	 *
	 * @param response the accepted IT response, or null for the first run
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public ReviewDetailResponse.Run saveRun(Review review, Response response, int runNo,
			Map<ControlCode, Observation> observations, Instant now) {
		Map<ControlCode, FindingOutcome> outcomes = new EnumMap<>(ControlCode.class);
		observations.forEach((control, observation) -> {
			Rule rule = observation.setting().getRule();
			outcomes.put(control, evaluate(rule.getOperator(), rule.getTargetValue(), observation.value()));
		});
		List<ControlCode> gaps = outcomes.keySet()
			.stream()
			.filter(control -> outcomes.get(control) != FindingOutcome.PASS)
			.toList();
		int passed = outcomes.size() - gaps.size();

		Assessment run = assessments.save(new Assessment(review, response, runNo, now, passed));
		List<Finding> results = findings.saveAll(outcomes.entrySet().stream().map(outcome -> {
			Observation observation = observations.get(outcome.getKey());
			return new Finding(run, observation.setting(), observation.value(), outcome.getValue(),
					reason(observation));
		}).toList());
		review.changeStatus(gaps.isEmpty() ? ReviewStatus.READY_FOR_APPROVAL : ReviewStatus.GAPS_FOUND);
		audit(review, AuditAction.RUN_SAVED, AuditOutcome.SUCCESS, now,
				"Run " + runNo + ". " + passed + " of " + outcomes.size() + " passed." + (gaps.isEmpty() ? ""
						: gaps.stream().map(ControlCode::name).collect(Collectors.joining(", ", " Gaps: ", "."))));
		return ReviewDetailResponse.run(run, results);
	}

	/** Compares a valid value with the target of its rule. The maximum itself passes. */
	static FindingOutcome evaluate(ComparisonOperator operator, String target, String observed) {
		boolean passes = switch (operator) {
			case EQ -> observed.equals(target);
			case LTE -> new BigInteger(observed).compareTo(new BigInteger(target)) <= 0;
		};
		return passes ? FindingOutcome.PASS : FindingOutcome.GAP;
	}

	private static String reason(Observation observation) {
		Rule rule = observation.setting().getRule();
		return "Observed " + observation.value() + ", required "
				+ (rule.getOperator() == ComparisonOperator.LTE ? "at most " : "") + rule.getTargetValue() + ".";
	}

	private void audit(Review review, AuditAction action, AuditOutcome outcome, Instant now, String detail) {
		auditEvents
			.save(new AuditEvent(review, review.getOfficer(), ActorType.OFFICER, action, now, outcome, detail));
	}

}
