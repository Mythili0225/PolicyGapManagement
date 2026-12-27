package com.policygapmanagement.schema;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.persistence.LockModeType;

import org.junit.jupiter.api.Test;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ComparisonOperator;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.entity.Approval;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.entity.Rule;
import com.policygapmanagement.entity.Setting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Locking, permissions, transactions and the V6 rules, seen through JPA. */
class PersistenceRulesIT extends PersistenceTestSupport {

	// Optimistic locking

	@Test
	void staleReviewIsRejected() {
		confirm();
		assertThatThrownBy(() -> commit(() -> {
			Review stale = review();
			commit(() -> review().changeStatus(ReviewStatus.EVIDENCE_NEEDED));
			stale.changeStatus(ReviewStatus.GAPS_FOUND);
		})).isInstanceOf(ObjectOptimisticLockingFailureException.class);
		assertThat(review().getStatus()).isEqualTo(ReviewStatus.EVIDENCE_NEEDED);
		assertThat(review().getRevision()).isEqualTo(2);
	}

	@Test
	void everyCommandIncreasesTheRevisionOnce() {
		confirm();
		assertThat(review().getRevision()).isEqualTo(1);
		commit(() -> {
			reviews.findForRevisionIncrement(seed.review(), seed.officer()).orElseThrow();
		});
		assertThat(review().getRevision()).isEqualTo(2);
		commit(() -> review().changeStatus(ReviewStatus.EVIDENCE_NEEDED));
		assertThat(review().getRevision()).isEqualTo(3);
		// Reading does not count as a change.
		commit(() -> assertThat(review().getStatus()).isEqualTo(ReviewStatus.EVIDENCE_NEEDED));
		assertThat(review().getRevision()).isEqualTo(3);
	}

	@Test
	void incrementDetectsAConcurrentCommand() {
		confirm();
		assertThatThrownBy(() -> commit(() -> {
			reviews.findForRevisionIncrement(seed.review(), seed.officer()).orElseThrow();
			commit(() -> review().changeStatus(ReviewStatus.EVIDENCE_NEEDED));
		})).isInstanceOf(ObjectOptimisticLockingFailureException.class);
		assertThat(review().getRevision()).isEqualTo(2);
	}

	@Test
	void everyDraftIncreasesTheRevisionOnce() {
		confirm();
		// The first draft changes the status. The second finds it already set, which Hibernate does not count.
		commit(this::saveDraft);
		assertThat(review().getRevision()).isEqualTo(2);
		commit(this::saveDraft);
		assertThat(review().getRevision()).isEqualTo(3);

		assertThat(review().getStatus()).isEqualTo(ReviewStatus.EVIDENCE_NEEDED);
		assertThat(settings.findByReviewId(seed.review())).hasSize(1);
		assertThat(assessments.findFirstByReviewIdOrderByRunNoDesc(seed.review())).isEmpty();
		assertThat(owner.queryForList("select action || ' ' || outcome from audit_event where review_id = ?",
				String.class, seed.review()))
			.containsExactly("DRAFT_SAVED INCOMPLETE", "DRAFT_SAVED INCOMPLETE");
	}

	@Test
	void settingTheSameStatusDoesNotIncreaseTheRevision() {
		confirm();
		commit(() -> review().changeStatus(ReviewStatus.READY_TO_ASSESS));
		assertThat(review().getRevision()).isEqualTo(1);
	}

	/** Shows why a review that is already loaded needs EntityManager.lock instead. */
	@Test
	void findForRevisionIncrementHasNoEffectOnALoadedReview() {
		confirm();
		commit(() -> {
			review();
			reviews.findForRevisionIncrement(seed.review(), seed.officer()).orElseThrow();
		});
		assertThat(review().getRevision()).isEqualTo(1);
	}

	/** Shows why services must compare If-Match: Hibernate cannot know which revision the browser had. */
	@Test
	void lockingAloneAcceptsAnOutdatedBrowserCopy() {
		confirm();
		long seenByBrowser = review().getRevision();
		commit(() -> review().changeStatus(ReviewStatus.EVIDENCE_NEEDED));
		commit(() -> {
			Review current = review();
			assertThat(current.getRevision()).isNotEqualTo(seenByBrowser);
			current.changeStatus(ReviewStatus.GAPS_FOUND);
		});
		assertThat(review().getStatus()).isEqualTo(ReviewStatus.GAPS_FOUND);
	}

	// Permissions and immutable records

	@Test
	void changesToImmutableRecordsAreNeverWritten() {
		Assessment run = firstRun(false);
		commit(() -> {
			Finding gap = findings.findByAssessmentIdAndOutcome(run.getId(), FindingOutcome.GAP).getFirst();
			ReflectionTestUtils.setField(gap, "outcome", FindingOutcome.PASS);
			ReflectionTestUtils.setField(review(), "createdAt", now().plusSeconds(60));
		});
		assertThat(findings.findByAssessmentIdAndOutcome(run.getId(), FindingOutcome.GAP)).hasSize(1);
		assertThat(review().getCreatedAt()).isBeforeOrEqualTo(now());
	}

	@Test
	void databaseRefusesDeletesThroughJpa() {
		Assessment run = firstRun(false);
		AuditEvent event = commit(() -> auditEvents.save(new AuditEvent(review(), null, ActorType.SYSTEM,
				AuditAction.RUN_SAVED, now(), AuditOutcome.SUCCESS, null)));
		refused("42501", "permission denied",
				() -> entityManager.remove(findings.findByAssessmentId(run.getId()).getFirst()));
		refused("42501", "permission denied",
				() -> entityManager.remove(entityManager.find(AuditEvent.class, event.getId())));
		refused("42501", "permission denied",
				() -> entityManager.createNativeQuery("update audit_event set detail = 'x'").executeUpdate());
		assertThat(owner.queryForObject("select count(*) from audit_event where review_id = ? and detail is null",
				Integer.class, seed.review()))
			.isEqualTo(1);
	}

	// Transactions

	@Test
	void statusAndAuditEventAreSavedTogether() {
		commit(() -> {
			Review review = review();
			review.confirm(now());
			auditEvents.save(new AuditEvent(review, review.getOfficer(), ActorType.OFFICER,
					AuditAction.POLICY_CONFIRMED, now(), AuditOutcome.SUCCESS, null));
		});
		assertThat(review().getStatus()).isEqualTo(ReviewStatus.READY_TO_ASSESS);
		assertThat(auditCount()).isEqualTo(1);
	}

	@Test
	void failedAuditEventUndoesTheStatusChange() {
		refused(CHECK, "ck_audit_event_officer", () -> {
			Review review = review();
			review.confirm(now());
			// An officer event without an officer is invalid.
			auditEvents.save(new AuditEvent(review, null, ActorType.OFFICER, AuditAction.POLICY_CONFIRMED, now(),
					AuditOutcome.SUCCESS, null));
		});
		assertThat(review().getStatus()).isEqualTo(ReviewStatus.REVIEW_REQUIREMENTS);
		// A command that fails leaves the revision as it was.
		assertThat(review().getRevision()).isZero();
		assertThat(auditCount()).isZero();
	}

	// V6 rules

	@Test
	void rulesCanBeEditedUntilConfirmed() {
		commit(() -> lockRule().edit("Section 4.3", ComparisonOperator.LTE, "10", "min"));
		assertThat(lockRule().getTargetValue()).isEqualTo("10");
		confirm();
		refused(CHECK, "A confirmed policy version cannot change",
				() -> lockRule().edit("Section 4.3", ComparisonOperator.LTE, "15", "min"));
		assertThat(lockRule().getTargetValue()).isEqualTo("10");
	}

	@Test
	void confirmationIsFinal() {
		confirm();
		refused(CHECK, "A confirmation cannot be changed or withdrawn", () -> review().confirm(now().plusSeconds(60)));
	}

	@Test
	void incompleteRunFailsAtCommitAndLeavesNothing() {
		confirm();
		AtomicBoolean reachedCommit = new AtomicBoolean();
		refused(CHECK, "one finding for each of the five controls", () -> {
			recordSettings(true);
			assessments.save(new Assessment(review(), null, 1, now(), 5));
			entityManager.flush();
			reachedCommit.set(true);
		});
		assertThat(reachedCommit).isTrue();
		assertThat(assessments.findFirstByReviewIdOrderByRunNoDesc(seed.review())).isEmpty();
		assertThat(settings.findByReviewId(seed.review())).isEmpty();
	}

	@Test
	void unverifiedFindingCannotBePartOfARun() {
		confirm();
		refused(CHECK, "cannot contain UNVERIFIED", () -> {
			List<Setting> recorded = recordSettings(true);
			Assessment run = assessments.save(new Assessment(review(), null, 1, now(), 4));
			findings.saveAll(recorded.stream()
				.map(setting -> new Finding(run, setting, setting.getObservedValue(),
						setting.getRule().getControlCode() == ControlCode.LOCK ? FindingOutcome.UNVERIFIED
								: FindingOutcome.PASS,
						null))
				.toList());
		});
	}

	@Test
	void assessedSettingsAndDecidedResponsesAreFrozen() {
		Response response = requestCorrection(firstRun(false));
		refused(CHECK, "Initial settings cannot change after an assessment",
				() -> settings.findByReviewId(seed.review()).getFirst().record("BLOCKED", "Changed", now()));
		commit(() -> latest(response).returnToIt("Wrong device"));
		refused(CHECK, "An accepted or returned response cannot change", () -> latest(response).returnToIt("Other"));
	}

	@Test
	void onlyTheLatestPassingRunCanBeApproved() {
		Assessment passing = firstRun(true);
		commit(() -> saveRun(2, null, false));
		refused(CHECK, "A newer assessment exists", () -> approve(passing));
		refused(CHECK, "All five controls must pass",
				() -> approve(assessments.findFirstByReviewIdOrderByRunNoDesc(seed.review()).orElseThrow()));
		assertThat(approvals.findByReviewId(seed.review())).isEmpty();
	}

	/** Follows the steps in the README for a command that may or may not change the review. */
	private void saveDraft() {
		Review review = review();
		if (settings.findByReviewId(seed.review()).isEmpty()) {
			Setting setting = new Setting(review, lockRule());
			setting.record("10", null, null);
			settings.saveAll(List.of(setting));
		}
		if (review.getStatus() == ReviewStatus.EVIDENCE_NEEDED) {
			entityManager.lock(review, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
		}
		else {
			review.changeStatus(ReviewStatus.EVIDENCE_NEEDED);
		}
		auditEvents.save(new AuditEvent(review, review.getOfficer(), ActorType.OFFICER, AuditAction.DRAFT_SAVED, now(),
				AuditOutcome.INCOMPLETE, null));
	}

	private void approve(Assessment run) {
		approvals.save(new Approval(review(), run, review().getOfficer(), now()));
	}

	private Response latest(Response response) {
		return responses.findFirstByCorrectionIdOrderByVersionDesc(response.getCorrection().getId()).orElseThrow();
	}

	private Rule lockRule() {
		return rules.findByPolicyId(seed.policy())
			.stream()
			.filter(rule -> rule.getControlCode() == ControlCode.LOCK)
			.findFirst()
			.orElseThrow();
	}

	private int auditCount() {
		return owner.queryForObject("select count(*) from audit_event where review_id = ?", Integer.class,
				seed.review());
	}

	/** Expects PostgreSQL to refuse the transaction with the given SQLSTATE and message. */
	private void refused(String sqlState, String message, Runnable work) {
		Throwable error = catchThrowable(() -> commit(work));
		assertThat(error).as(message).isNotNull();
		if (sqlState.equals(CHECK)) {
			assertThat(error).isInstanceOf(DataIntegrityViolationException.class);
		}
		SQLException cause = (SQLException) NestedExceptionUtils.getMostSpecificCause(error);
		assertThat(cause.getSQLState()).isEqualTo(sqlState);
		assertThat(cause.getMessage()).contains(message);
	}

}
