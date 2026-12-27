package com.policygapmanagement.schema;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.CorrectionItem;
import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.entity.Finding;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.entity.Setting;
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
import com.policygapmanagement.repository.SettingRepository;
import com.policygapmanagement.schema.SchemaFixture.Seed;

/** One preloaded review per test, used through the repositories and deleted afterwards. */
abstract class PersistenceTestSupport extends SchemaTestSupport {

	@Autowired
	ApprovalRepository approvals;

	@Autowired
	AssessmentRepository assessments;

	@Autowired
	AuditEventRepository auditEvents;

	@Autowired
	CorrectionRepository corrections;

	@Autowired
	CorrectionItemRepository correctionItems;

	@Autowired
	EvidenceRepository evidence;

	@Autowired
	EvidenceReviewRepository evidenceReviews;

	@Autowired
	FindingRepository findings;

	@Autowired
	ResponseRepository responses;

	@Autowired
	ReviewRepository reviews;

	@Autowired
	RuleRepository rules;

	@Autowired
	SettingRepository settings;

	@Autowired
	EntityManager entityManager;

	@Autowired
	private PlatformTransactionManager transactionManager;

	Seed seed;

	@BeforeEach
	void commitSeed() {
		seed = ownerTransaction.execute(status -> SchemaFixture.seed(owner, "IT-" + UUID.randomUUID()));
	}

	@AfterEach
	void deleteOwnRows() {
		if (seed != null) {
			ownerTransaction.executeWithoutResult(status -> SchemaFixture.delete(owner, seed));
		}
	}

	/** Runs work in its own JPA transaction, even inside another one, and commits it. */
	<T> T commit(Supplier<T> work) {
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		return transaction.execute(status -> work.get());
	}

	void commit(Runnable work) {
		commit(() -> {
			work.run();
			return null;
		});
	}

	static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MILLIS);
	}

	Review review() {
		return reviews.findByIdAndOfficerId(seed.review(), seed.officer()).orElseThrow();
	}

	void confirm() {
		commit(() -> review().confirm(now()));
	}

	/** Records all five settings. USB fails unless compliant. */
	List<Setting> recordSettings(boolean compliant) {
		Review review = review();
		return settings.saveAll(rules.findByPolicyId(seed.policy()).stream().map(rule -> {
			Setting setting = new Setting(review, rule);
			setting.record((compliant ? SchemaFixture.COMPLIANT : SchemaFixture.USB_GAP)
				.get(rule.getControlCode().name()), "Test inventory", now());
			return setting;
		}).toList());
	}

	Assessment saveRun(int runNo, Response response, boolean compliant) {
		List<Setting> recorded = settings.findByReviewId(seed.review());
		Assessment run = assessments.save(new Assessment(review(), response, runNo, now(), compliant ? 5 : 4));
		findings.saveAll(recorded.stream().map(setting -> {
			String control = setting.getRule().getControlCode().name();
			String value = (compliant ? SchemaFixture.COMPLIANT : SchemaFixture.USB_GAP).get(control);
			boolean gap = !compliant && control.equals("USB");
			return new Finding(run, setting, value, gap ? FindingOutcome.GAP : FindingOutcome.PASS,
					gap ? "Must be blocked" : null);
		}).toList());
		return run;
	}

	Assessment firstRun(boolean compliant) {
		confirm();
		return commit(() -> {
			recordSettings(compliant);
			return saveRun(1, null, compliant);
		});
	}

	Response requestCorrection(Assessment run) {
		return commit(() -> {
			Correction correction = corrections
				.save(new Correction(run, "IT", LocalDate.of(2027, 1, 5), "Block USB storage."));
			correctionItems.saveAll(findings.findByAssessmentIdAndOutcome(run.getId(), FindingOutcome.GAP)
				.stream()
				.map(gap -> new CorrectionItem(correction, gap, gap.getSetting().getRule().getTargetValue()))
				.toList());
			return respond(correction, 1);
		});
	}

	Response respond(Correction correction, int version) {
		Response response = responses.save(new Response(correction, version, now()));
		evidence.saveAll(correctionItems.findByCorrectionId(correction.getId())
			.stream()
			.map(item -> new Evidence(response, item, "PC-TEST", "Test IT", now(), "Simulated write", "BLOCKED",
					"Denied", seed.tag() + "/" + correction.getId() + "/v" + version + ".pdf"))
			.toList());
		return response;
	}

}
