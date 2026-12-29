package com.policygapmanagement.schema;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.CorrectionStatus;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.OfficerRole;
import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.entity.Approval;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.AuditEvent;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.entity.EvidenceReview;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.entity.Rule;
import com.policygapmanagement.entity.Setting;
import com.policygapmanagement.repository.AssignedReview;
import com.policygapmanagement.repository.AssignmentRepository;
import com.policygapmanagement.repository.OfficerRepository;
import com.policygapmanagement.repository.PolicyRepository;

import static org.assertj.core.api.Assertions.assertThat;

/** Uses every repository as the runtime account. */
class RepositoryIT extends PersistenceTestSupport {

	@Autowired
	private OfficerRepository officers;

	@Autowired
	private AssignmentRepository assignments;

	@Autowired
	private PolicyRepository policies;

	@Test
	void findsOnlyActiveOfficersByLoginName() {
		assertThat(officers.findByLoginNameAndActiveTrue(seed.tag())).isEmpty();
		owner.update("update officer set active = true where officer_id = ?", seed.officer());
		assertThat(officers.findByLoginNameAndActiveTrue(seed.tag())).hasValueSatisfying(officer -> {
			assertThat(officer.getId()).isEqualTo(seed.officer());
			assertThat(officer.getRole()).isEqualTo(OfficerRole.SECURITY_OFFICER);
		});
		assertThat(officers.findById(seed.officer())).isPresent();
	}

	@Test
	void findsPreloadedData() {
		assertThat(assignments.findById(seed.assignment())).hasValueSatisfying(assignment -> {
			assertThat(assignment.getDeviceRef()).isEqualTo("PC-TEST");
			assertThat(assignment.getStartDate()).isEqualTo("2027-01-01");
			assertThat(assignment.getEndDate()).isNull();
		});
		assertThat(policies.findById(seed.policy())).isPresent();
		assertThat(policies.findByClientRefAndProjectRefAndVersion(seed.tag(), "PRJ", "1")).isPresent();
		assertThat(policies.findByClientRefAndProjectRefAndVersion(seed.tag(), "PRJ", "2")).isEmpty();
		assertThat(rules.findByPolicyId(seed.policy())).extracting(Rule::getControlCode)
			.containsExactlyInAnyOrder(ControlCode.values());
	}

	@Test
	void readsNamesInBothLanguages() {
		// The fixture has an employee name only.
		assertThat(officers.findById(seed.officer()).orElseThrow().getOfficerName())
			.isEqualTo(new LocalizedName(seed.tag(), seed.tag()));
		assertThat(review().getAssignment().getEmployeeName())
			.isEqualTo(new LocalizedName("Test Employee", "Test Employee"));
		assertThat(review().getAssignment().getProjectName()).isEqualTo(new LocalizedName("PRJ", "PRJ"));

		owner.update("update officer set officer_name = 'Test Officer', officer_name_ja = '試験 担当' where officer_id = ?",
				seed.officer());
		owner.update("""
				update assignment set employee_name_ja = '試験 社員', project_name_ja = '試験案件'
				where assignment_id = ?""", seed.assignment());
		assertThat(officers.findById(seed.officer()).orElseThrow().getOfficerName())
			.isEqualTo(new LocalizedName("Test Officer", "試験 担当"));
		assertThat(review().getAssignment().getEmployeeName()).isEqualTo(new LocalizedName("Test Employee", "試験 社員"));
		assertThat(review().getAssignment().getProjectName()).isEqualTo(new LocalizedName("試験案件", "試験案件"));
	}

	@Test
	void findsAssignedReviewsWithOptionalFilters() {
		SchemaFixture.Seed second = ownerTransaction.execute(status -> SchemaFixture.sharePolicy(owner, seed));
		confirm();
		assertThat(ids(null, null)).containsExactly(seed.review(), second.review());
		assertThat(ids(seed.tag(), ReviewStatus.READY_TO_ASSESS)).containsExactly(seed.review());
		assertThat(ids(null, ReviewStatus.REVIEW_REQUIREMENTS)).containsExactly(second.review());
		assertThat(ids("other", null)).isEmpty();
		assertThat(reviews.findAssigned(-1L, null, null)).isEmpty();
		assertThat(reviews.findByIdAndOfficerId(seed.review(), -1L)).isEmpty();
	}

	private List<Long> ids(String clientRef, ReviewStatus status) {
		return reviews.findAssigned(seed.officer(), clientRef, status).stream().map(AssignedReview::reviewId).toList();
	}

	@Test
	void loadsRelationshipsOnlyWhenAsked() {
		var loaded = entityManager.getEntityManagerFactory().getPersistenceUnitUtil();
		Review review = review();
		assertThat(loaded.isLoaded(review, "assignment")).isTrue();
		assertThat(loaded.isLoaded(review, "policy")).isTrue();
		assertThat(loaded.isLoaded(review, "officer")).isFalse();
		assertThat(loaded.isLoaded(rules.findByPolicyId(seed.policy()).getFirst(), "policy")).isFalse();
	}

	@Test
	void savesAndCompletesADraft() {
		confirm();
		Instant observedAt = now();
		commit(() -> settings.saveAll(List.of(new Setting(review(), rules.findByPolicyId(seed.policy()).getFirst()))));
		assertThat(settings.findByReviewId(seed.review())).singleElement()
			.satisfies(draft -> assertThat(draft.getObservedValue()).isNull());
		commit(() -> settings.findByReviewId(seed.review()).getFirst().record("BLOCKED", "Test inventory", observedAt));
		assertThat(settings.findByReviewId(seed.review())).singleElement().satisfies(setting -> {
			assertThat(setting.getObservedValue()).isEqualTo("BLOCKED");
			assertThat(setting.getObservedAt()).isEqualTo(observedAt);
		});
		assertThat(assessments.findFirstByReviewIdOrderByRunNoDesc(seed.review())).isEmpty();
	}

	/** Failed run, returned response, replacement, recheck and approval. */
	@Test
	void carriesOutAWholeReview() {
		Assessment failed = firstRun(false);
		assertThat(findings.findByAssessmentId(failed.getId())).hasSize(5);
		assertThat(findings.findByAssessmentIdAndOutcome(failed.getId(), FindingOutcome.GAP)).singleElement()
			.satisfies(gap -> assertThat(gap.getSetting().getRule().getControlCode()).isEqualTo(ControlCode.USB));
		assertThat(corrections.findCurrent(seed.review())).isEmpty();

		Response first = requestCorrection(failed);
		Correction correction = corrections.findCurrent(seed.review()).orElseThrow();
		assertThat(correction.getStatus()).isEqualTo(CorrectionStatus.OPEN);
		commit(() -> latest(correction).returnToIt("Wrong device"));
		commit(() -> respond(correction, 2));

		Response second = latest(correction);
		assertThat(second.getVersion()).isEqualTo(2);
		assertThat(second.getDecision()).isEqualTo(ResponseDecision.PENDING);
		Evidence report = evidence.findByResponseId(second.getId()).getFirst();
		assertThat(evidenceReviews.findById(report.getId())).isEmpty();
		commit(() -> evidenceReviews.save(new EvidenceReview(report, review().getOfficer(), now())));
		commit(() -> evidenceReviews.findById(report.getId()).orElseThrow().markReviewed(now()));
		assertThat(evidenceReviews.findByEvidenceResponseId(second.getId())).singleElement()
			.satisfies(mark -> assertThat(mark.getReviewedAt()).isNotNull());

		commit(() -> {
			Response accepted = latest(correction);
			accepted.accept();
			corrections.findCurrent(seed.review()).orElseThrow().close();
			saveRun(2, accepted, true);
		});
		Assessment passed = assessments.findFirstByReviewIdOrderByRunNoDesc(seed.review()).orElseThrow();
		assertThat(passed.getRunNo()).isEqualTo(2);
		assertThat(passed.getPassedCount()).isEqualTo(5);
		assertThat(assessments.findByReviewIdAndRunNo(seed.review(), 1)).map(Assessment::getId)
			.contains(failed.getId());
		// The latest run passed, so nothing is waiting for correction.
		assertThat(corrections.findCurrent(seed.review())).isEmpty();

		commit(() -> {
			Review review = review();
			approvals.save(new Approval(review, passed, review.getOfficer(), now()));
			review.changeStatus(ReviewStatus.APPROVED);
		});
		assertThat(approvals.findByReviewId(seed.review())).hasValueSatisfying(approval -> {
			assertThat(approval.getId()).isEqualTo(seed.review());
			assertThat(approval.getAssessment().getId()).isEqualTo(passed.getId());
			assertThat(approval.getOfficer().getLoginName()).isEqualTo(seed.tag());
		});

		// Earlier versions and results are still there.
		assertThat(responses.findByIdAndCorrectionAssessmentReviewOfficerId(first.getId(), seed.officer()))
			.hasValueSatisfying(returned -> {
				assertThat(returned.getDecision()).isEqualTo(ResponseDecision.RETURNED);
				assertThat(returned.getReturnReason()).isEqualTo("Wrong device");
			});
		assertThat(findings.findByAssessmentIdAndOutcome(failed.getId(), FindingOutcome.GAP)).hasSize(1);

		// Direct IDs only work for the responsible officer.
		assertThat(corrections.findByIdAndAssessmentReviewOfficerId(correction.getId(), seed.officer())).isPresent();
		assertThat(corrections.findByIdAndAssessmentReviewOfficerId(correction.getId(), -1L)).isEmpty();
		assertThat(responses.findByIdAndCorrectionAssessmentReviewOfficerId(first.getId(), -1L)).isEmpty();
		assertThat(evidence.findByIdAndResponseCorrectionAssessmentReviewOfficerId(report.getId(), seed.officer()))
			.isPresent();
		assertThat(evidence.findByIdAndResponseCorrectionAssessmentReviewOfficerId(report.getId(), -1L)).isEmpty();

		// What JDBC sees in the tables.
		assertThat(owner.queryForMap("select status, confirmed_at is not null as confirmed from review where review_id = ?",
				seed.review()))
			.isEqualTo(Map.of("status", "APPROVED", "confirmed", true));
		assertThat(owner.queryForList("select distinct outcome from finding where run_id = ? order by 1", String.class,
				failed.getId()))
			.containsExactly("GAP", "PASS");
	}

	private Response latest(Correction correction) {
		return responses.findFirstByCorrectionIdOrderByVersionDesc(correction.getId()).orElseThrow();
	}

	@Test
	void pagesAuditHistoryNewestFirst() {
		Instant start = now();
		commit(() -> {
			Review review = review();
			for (int i = 0; i < 120; i++) {
				// Three events share each timestamp, so the ID has to break ties.
				auditEvents.save(new AuditEvent(review, i % 2 == 0 ? review.getOfficer() : null,
						i % 2 == 0 ? ActorType.OFFICER : ActorType.SIMULATED_IT, AuditAction.OPENED,
						start.plusSeconds(i / 3), AuditOutcome.SUCCESS, "Event " + i));
			}
		});
		List<AuditEvent> seen = new ArrayList<>();
		List<Integer> sizes = new ArrayList<>();
		ScrollPosition position = ScrollPosition.keyset();
		Window<AuditEvent> page;
		do {
			page = auditEvents.findFirst50ByReviewIdOrderByOccurredAtDescIdDesc(seed.review(), position);
			sizes.add(page.size());
			seen.addAll(page.getContent());
			position = page.positionAt(page.size() - 1);
			// An event added while paging must not shift the next page.
			commit(() -> auditEvents.save(new AuditEvent(review(), null, ActorType.SYSTEM, AuditAction.DRAFT_SAVED,
					start.plusSeconds(999), AuditOutcome.INCOMPLETE, "Later")));
		}
		while (page.hasNext());

		assertThat(sizes).containsExactly(50, 50, 20);
		List<String> expected = new ArrayList<>();
		for (int i = 119; i >= 0; i--) {
			expected.add("Event " + i);
		}
		assertThat(seen).extracting(AuditEvent::getDetail).containsExactlyElementsOf(expected);
		assertThat(owner.queryForList("""
				select distinct actor_type || ' ' || action || ' ' || outcome from audit_event
				where review_id = ? order by 1""", String.class, seed.review()))
			.containsExactly("OFFICER OPENED SUCCESS", "SIMULATED_IT OPENED SUCCESS", "SYSTEM DRAFT_SAVED INCOMPLETE");
	}

}
