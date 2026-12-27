package com.policygapmanagement.schema;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.policygapmanagement.schema.SchemaFixture.Run;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.schema.SchemaFixture.COMPLIANT;
import static com.policygapmanagement.schema.SchemaFixture.USB_GAP;
import static org.assertj.core.api.Assertions.assertThat;

/** Rules of migration V6, tried as the runtime account with real commits. */
class ReviewRulesIT extends SchemaTestSupport {

	private Seed seed;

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

	// Confirmation

	@Test
	void confirmationIsFinal() {
		SchemaFixture.confirm(app, seed);
		String reason = "A confirmation cannot be changed or withdrawn";
		rejectedBecause(reason, app,
				"update review set status = 'REVIEW_REQUIREMENTS', confirmed_at = null where review_id = ?",
				seed.review());
		rejectedBecause(reason, app,
				"update review set confirmed_at = confirmed_at + interval '1 day' where review_id = ?", seed.review());
		// Other changes to the same row still work, even when they repeat the timestamp.
		assertThat(app.update("""
				update review set status = 'GAPS_FOUND', confirmed_at = confirmed_at, revision = revision + 1
				where review_id = ?""", seed.review())).isEqualTo(1);
	}

	@Test
	void policyConfirmedByOneReviewIsFrozenForAll() {
		Seed other = ownerTransaction.execute(status -> SchemaFixture.sharePolicy(owner, seed));
		String edit = "update rule set target_value = '10' where rule_id = ?";
		long lock = seed.rules().get("LOCK");
		assertThat(app.update(edit, lock)).isEqualTo(1);

		SchemaFixture.confirm(app, seed);
		String reason = "A confirmed policy version cannot change";
		rejectedBecause(reason, app, edit, lock);
		rejectedBecause(reason, owner, "delete from rule where rule_id = ?", lock);
		rejectedBecause(reason, owner, """
				insert into rule (policy_id, control_code, clause, operator, target_value)
				values (?, 'USB', 'Section 4', 'EQ', 'BLOCKED')""", seed.policy());
		rejectedBecause(reason, owner, "update policy set effective_date = '2026-01-01' where policy_id = ?",
				seed.policy());
		// The other review can still confirm the frozen version.
		SchemaFixture.confirm(app, other);
	}

	// Assessment

	@Test
	void completeRunsAreSavedWithOrWithoutGaps() {
		SchemaFixture.confirm(app, seed);
		Run run = appTransaction.execute(status -> SchemaFixture.run(app, seed));
		assertThat(app.queryForObject("select passed_count from assessment where run_id = ?", Integer.class,
				run.run()))
			.isEqualTo(4);
	}

	@Test
	void runNeedsConfirmedRequirements() {
		commitRejectedBecause("The requirements are not confirmed", () -> SchemaFixture.run(app, seed));
		assertThat(runs()).isZero();
	}

	static Stream<Arguments> incompleteSettings() {
		return Stream.of(Arguments.of("observed_value = null", "missing or invalid value"),
				Arguments.of("observed_value = '0'", "missing or invalid value"),
				Arguments.of("observed_value = 'ENABLED'", "missing or invalid value"),
				Arguments.of("source = null", "no source"), Arguments.of("source = ' '", "no source"),
				Arguments.of("observed_at = null", "no observation date"));
	}

	@ParameterizedTest
	@MethodSource("incompleteSettings")
	void incompleteSettingsStayADraft(String defect, String reason) {
		SchemaFixture.confirm(app, seed);
		Map<String, Long> settings = appTransaction
			.execute(status -> SchemaFixture.settings(app, seed, COMPLIANT));
		long lock = settings.get("LOCK");
		app.update("update setting set " + defect + " where setting_id = ?", lock);

		commitRejectedBecause(reason, () -> SchemaFixture.saveRun(app, seed, settings, 1, null, COMPLIANT));
		assertThat(runs()).isZero();
		assertThat(app.queryForObject("select count(*) from setting where review_id = ?", Integer.class,
				seed.review()))
			.isEqualTo(5);

		// The draft can be completed and then assessed.
		app.update("""
				update setting set observed_value = '5', source = 'Test inventory', observed_at = now()
				where setting_id = ?""", lock);
		appTransaction.execute(status -> SchemaFixture.saveRun(app, seed, settings, 1, null, COMPLIANT));
		assertThat(runs()).isEqualTo(1);
	}

	static Stream<Arguments> invalidFindings() {
		String five = "one finding for each of the five controls";
		return Stream.of(Arguments.of(0, "PASS", "5", 0, five), Arguments.of(4, "PASS", "5", 4, five),
				Arguments.of(5, "UNVERIFIED", "5", 4, "cannot contain UNVERIFIED"),
				Arguments.of(5, "PASS", "", 5, "missing or invalid value"),
				Arguments.of(5, "PASS", "5", 4, "passed_count does not match"),
				Arguments.of(5, "GAP", "6", 5, "passed_count does not match"));
	}

	/** Saves the given number of findings. The last control, LOCK, gets the given outcome and value. */
	@ParameterizedTest
	@MethodSource("invalidFindings")
	void invalidRunsAreRejectedAtCommit(int findings, String outcome, String value, int passedCount, String reason) {
		SchemaFixture.confirm(app, seed);
		commitRejectedBecause(reason, () -> {
			Map<String, Long> settings = SchemaFixture.settings(app, seed, COMPLIANT);
			long run = SchemaFixture.insert(app, """
					insert into assessment (review_id, run_no, assessed_at, passed_count)
					values (?, 1, now(), ?) returning run_id""", seed.review(), passedCount);
			Stream.of("USB", "MAIL", "DISK", "FIREWALL", "LOCK")
				.limit(findings)
				.forEach(control -> SchemaFixture.finding(app, run, settings.get(control),
						control.equals("LOCK") ? value : COMPLIANT.get(control),
						control.equals("LOCK") ? outcome : "PASS"));
		});
		// The whole transaction is undone.
		assertThat(runs()).isZero();
		assertThat(app.queryForObject("select count(*) from setting where review_id = ?", Integer.class,
				seed.review()))
			.isZero();
	}

	// Approval

	@Test
	void compliantDeviceCanBeApprovedWithoutCorrection() {
		SchemaFixture.confirm(app, seed);
		SchemaFixture.approve(app, seed, passingFirstRun());
		assertThat(approvals()).isEqualTo(1);
	}

	@Test
	void correctedDeviceCanBeApproved() {
		Run failed = failedRun();
		long recheck = appTransaction
			.execute(status -> SchemaFixture.acceptAndRecheck(app, seed, failed, 2, COMPLIANT));
		approvalRejectedBecause("A newer assessment exists", failed.run());
		SchemaFixture.approve(app, seed, recheck);
		assertThat(approvals()).isEqualTo(1);
	}

	@Test
	void deviceCanBeApprovedAfterTwoCorrections() {
		Run first = failedRun();
		Run second = appTransaction.execute(status -> SchemaFixture.correct(app, seed, first.settings(),
				SchemaFixture.acceptAndRecheck(app, seed, first, 2, USB_GAP)));
		long third = appTransaction
			.execute(status -> SchemaFixture.acceptAndRecheck(app, seed, second, 3, COMPLIANT));
		SchemaFixture.approve(app, seed, third);
		assertThat(approvals()).isEqualTo(1);
	}

	@Test
	void runWithAGapCannotBeApproved() {
		approvalRejectedBecause("All five controls must pass", failedRun().run());
	}

	@Test
	void olderPassingRunCannotBeApprovedAfterANewerFailure() {
		SchemaFixture.confirm(app, seed);
		Map<String, Long> settings = appTransaction
			.execute(status -> SchemaFixture.settings(app, seed, COMPLIANT));
		long passing = appTransaction
			.execute(status -> SchemaFixture.saveRun(app, seed, settings, 1, null, COMPLIANT));
		appTransaction.execute(status -> SchemaFixture.saveRun(app, seed, settings, 2, null, USB_GAP));
		approvalRejectedBecause("A newer assessment exists", passing);
	}

	@Test
	void approvalNeedsAnAcceptedResponse() {
		Run failed = failedRun();
		SchemaFixture.markReviewed(app, seed, failed.evidence());
		// The response is still pending.
		long recheck = appTransaction.execute(status -> SchemaFixture.saveRun(app, seed, failed.settings(), 2,
				failed.response(), COMPLIANT));
		approvalRejectedBecause("does not follow from an accepted response", recheck);
		SchemaFixture.accept(app, failed.response());
		// The correction is still open.
		approvalRejectedBecause("no accepted and reviewed evidence", recheck);
		SchemaFixture.close(app, failed.correction());
		SchemaFixture.approve(app, seed, recheck);
	}

	@Test
	void approvalNeedsReviewedEvidence() {
		Run failed = failedRun();
		SchemaFixture.accept(app, failed.response());
		SchemaFixture.close(app, failed.correction());
		long recheck = appTransaction.execute(status -> SchemaFixture.saveRun(app, seed, failed.settings(), 2,
				failed.response(), COMPLIANT));
		approvalRejectedBecause("no accepted and reviewed evidence", recheck);
	}

	@Test
	void approvalNeedsEvidenceForTheAssignedDevice() {
		Run failed = failedRun();
		app.update("update response set decision = 'RETURNED', return_reason = 'Test' where response_id = ?",
				failed.response());
		long response = SchemaFixture.response(app, failed.correction(), 2);
		long evidence = SchemaFixture.evidence(app, response, failed.item(), seed.tag() + "/v2.pdf", "PC-999");
		SchemaFixture.markReviewed(app, seed, evidence);
		SchemaFixture.accept(app, response);
		SchemaFixture.close(app, failed.correction());
		long recheck = appTransaction.execute(
				status -> SchemaFixture.saveRun(app, seed, failed.settings(), 2, response, COMPLIANT));
		approvalRejectedBecause("no accepted and reviewed evidence for this device", recheck);
	}

	private void approvalRejectedBecause(String reason, long run) {
		rejectedBecause(reason, app,
				"insert into approval (review_id, run_id, officer_id, approved_at) values (?, ?, ?, now())",
				seed.review(), run, seed.officer());
		assertThat(approvals()).isZero();
	}

	private Run failedRun() {
		SchemaFixture.confirm(app, seed);
		return appTransaction.execute(status -> SchemaFixture.run(app, seed));
	}

	private long passingFirstRun() {
		return appTransaction.execute(status -> SchemaFixture.saveRun(app, seed,
				SchemaFixture.settings(app, seed, COMPLIANT), 1, null, COMPLIANT));
	}

	private int runs() {
		return app.queryForObject("select count(*) from assessment where review_id = ?", Integer.class,
				seed.review());
	}

	private int approvals() {
		return app.queryForObject("select count(*) from approval where review_id = ?", Integer.class, seed.review());
	}

}
