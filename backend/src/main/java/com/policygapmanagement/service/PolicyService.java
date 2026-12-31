package com.policygapmanagement.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.dto.PolicyConfirmationRequest;
import com.policygapmanagement.dto.PolicyConfirmationResponse;
import com.policygapmanagement.entity.Assignment;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Policy;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.entity.Rule;
import com.policygapmanagement.exception.PolicyRejectedException;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.exception.ReviewStateException;
import com.policygapmanagement.exception.StaleRevisionException;
import com.policygapmanagement.repository.AuditEventRepository;
import com.policygapmanagement.repository.ReviewRepository;
import com.policygapmanagement.repository.RuleRepository;

/** Confirms the security requirements of a review (A06). */
@Service
public class PolicyService {

	private static final Pattern IF_MATCH = Pattern.compile("\"(\\d{1,18})\"");

	/** 1 to 200 characters without control characters, and not blank. */
	private static final Pattern CLAUSE = Pattern.compile("(?=.*\\S)\\P{Cntrl}{1,200}");

	private final ReviewRepository reviews;

	private final RuleRepository rules;

	private final AuditEventRepository auditEvents;

	private final EntityManager entityManager;

	public PolicyService(ReviewRepository reviews, RuleRepository rules, AuditEventRepository auditEvents,
			EntityManager entityManager) {
		this.reviews = reviews;
		this.rules = rules;
		this.auditEvents = auditEvents;
		this.entityManager = entityManager;
	}

	/**
	 * Saves the officer's rule corrections, confirms the policy version and records the event, all or nothing.
	 *
	 * <p>
	 * Locks the review first and its policy second. A repeated request therefore waits and then finds a new
	 * revision, and another review of the same policy waits and then finds it frozen. Everything that decides is
	 * read after its lock, which needs READ COMMITTED.
	 */
	@Transactional
	public PolicyConfirmationResponse confirm(long officerId, long reviewId, String ifMatch,
			PolicyConfirmationRequest request) {
		Review review = reviews.findForUpdate(reviewId, officerId).orElseThrow(RecordMissingException::new);
		requireRevision(ifMatch, review);
		if (review.getStatus() != ReviewStatus.REVIEW_REQUIREMENTS) {
			throw new ReviewStateException();
		}
		Policy policy = review.getPolicy();
		Map<ControlCode, PolicyConfirmationRequest.Rule> confirmed = validate(request, policy, review.getAssignment());

		lock(policy);
		boolean frozen = reviews.findFrozen(policy.getId());
		Map<ControlCode, Rule> stored = rules.findByPolicyId(policy.getId())
			.stream()
			.collect(Collectors.toMap(Rule::getControlCode, Function.identity(), (first, second) -> first,
					() -> new EnumMap<>(ControlCode.class)));
		List<String> changes = applyRules(stored, confirmed, frozen);
		// The database accepts rule changes only before the confirmation is written.
		entityManager.flush();

		Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		review.confirm(now);
		auditEvents.save(new AuditEvent(review, review.getOfficer(), ActorType.OFFICER, AuditAction.POLICY_CONFIRMED,
				now, AuditOutcome.SUCCESS, detail(policy, changes)));
		// Writes the review now, so the answer contains the new revision.
		entityManager.flush();
		return PolicyConfirmationResponse.of(review, List.copyOf(stored.values()));
	}

	/**
	 * Waits for other transactions that confirm this policy or edit its rules, and keeps them waiting until this
	 * one ends. The triggers of migration V6 take the same lock.
	 */
	private void lock(Policy policy) {
		entityManager
			.createNativeQuery("select 1 from pg_advisory_xact_lock(hashtextextended('policy', :id))", Integer.class)
			.setParameter("id", policy.getId())
			.getSingleResult();
	}

	/** A missing or unreadable header counts as outdated, because it does not show what the officer saw. */
	private static void requireRevision(String ifMatch, Review review) {
		Matcher matcher = IF_MATCH.matcher(ifMatch == null ? "" : ifMatch);
		if (!matcher.matches() || Long.parseLong(matcher.group(1)) != review.getRevision()) {
			throw new StaleRevisionException(review.getRevision());
		}
	}

	/** Returns one valid rule per control. Otherwise reports every problem at once. */
	private static Map<ControlCode, PolicyConfirmationRequest.Rule> validate(PolicyConfirmationRequest request,
			Policy policy, Assignment assignment) {
		Set<String> rejected = new LinkedHashSet<>();
		if (!assignment.getClientRef().equals(policy.getClientRef())
				|| !assignment.getProjectRef().equals(policy.getProjectRef())
				|| !policy.getVersion().equals(request.version())) {
			rejected.add("version");
		}
		if (!policy.getEffectiveDate().toString().equals(request.effectiveDate())
				|| policy.getEffectiveDate().isAfter(assignment.getStartDate())) {
			rejected.add("effectiveDate");
		}
		Map<ControlCode, PolicyConfirmationRequest.Rule> found = new EnumMap<>(ControlCode.class);
		for (PolicyConfirmationRequest.Rule rule : request.rules() == null
				? List.<PolicyConfirmationRequest.Rule>of() : request.rules()) {
			ControlCode control = rule == null ? null : control(rule.controlCode());
			if (control == null) {
				rejected.add("rules");
			}
			else if (found.put(control, rule) != null) {
				rejected.add(control.name());
			}
		}
		for (ControlCode control : ControlCode.values()) {
			if (!isValid(control, found.get(control))) {
				rejected.add(control.name());
			}
		}
		if (!Boolean.TRUE.equals(request.assignmentVerified())) {
			rejected.add("assignmentVerified");
		}
		if (!Boolean.TRUE.equals(request.requirementsReviewed())) {
			rejected.add("requirementsReviewed");
		}
		if (!rejected.isEmpty()) {
			throw new PolicyRejectedException(rejected);
		}
		return found;
	}

	private static ControlCode control(String code) {
		for (ControlCode control : ControlCode.values()) {
			if (control.name().equals(code)) {
				return control;
			}
		}
		return null;
	}

	private static boolean isValid(ControlCode control, PolicyConfirmationRequest.Rule rule) {
		return rule != null && control.operator().name().equals(rule.operator())
				&& control.allowsTarget(rule.targetValue()) && rule.clause() != null
				&& CLAUSE.matcher(rule.clause()).matches();
	}

	/** Changes the rules that differ. Returns what changed, for the audit history. */
	private static List<String> applyRules(Map<ControlCode, Rule> stored,
			Map<ControlCode, PolicyConfirmationRequest.Rule> confirmed, boolean frozen) {
		Set<String> rejected = new LinkedHashSet<>();
		List<String> changes = new ArrayList<>();
		confirmed.forEach((control, wanted) -> {
			Rule rule = stored.get(control);
			if (rule == null) {
				rejected.add(control.name());
				return;
			}
			String clause = wanted.clause().strip();
			boolean sameTarget = rule.getTargetValue().equals(wanted.targetValue());
			if (sameTarget && rule.getClause().equals(clause) && rule.getOperator() == control.operator()) {
				return;
			}
			if (frozen) {
				rejected.add(control.name());
				return;
			}
			changes.add(sameTarget ? control + " clause changed."
					: control + " changed from " + rule.getTargetValue() + " to " + wanted.targetValue() + ".");
			rule.edit(clause, control.operator(), wanted.targetValue(), rule.getUnit());
		});
		if (!rejected.isEmpty()) {
			throw new PolicyRejectedException(rejected);
		}
		return changes;
	}

	private static String detail(Policy policy, List<String> changes) {
		return String.join(" ", "Agreement " + policy.getVersion() + ".", String.join(" ", changes)).strip();
	}

}
