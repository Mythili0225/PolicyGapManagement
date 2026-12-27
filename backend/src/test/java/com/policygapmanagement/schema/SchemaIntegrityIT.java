package com.policygapmanagement.schema;

import org.junit.jupiter.api.Test;

import com.policygapmanagement.schema.SchemaFixture.Run;
import com.policygapmanagement.schema.SchemaFixture.Seed;

/** Tries to store invalid data. Every test is rolled back. */
class SchemaIntegrityIT extends SchemaTestSupport {

	@Test
	void rejectsMissingParents() {
		rolledBack(() -> {
			Seed seed = SchemaFixture.seed(owner, "TEST-A");
			rejectedInTransaction(FOREIGN_KEY, """
					insert into review (assignment_id, policy_id, officer_id, status, created_at)
					values (-1, ?, ?, 'REVIEW_REQUIREMENTS', now())""", seed.policy(), seed.officer());
			rejectedInTransaction(FOREIGN_KEY,
					"insert into finding (run_id, setting_id, effective_value, outcome) values (-1, -1, 'x', 'PASS')");
			rejectedInTransaction(FOREIGN_KEY, """
					insert into assessment (review_id, response_id, run_no, assessed_at, passed_count)
					values (?, -1, 1, now(), 0)""", seed.review());
		});
	}

	@Test
	void keepsParentsThatHaveHistory() {
		rolledBack(() -> {
			Seed seed = SchemaFixture.seed(owner, "TEST-A");
			SchemaFixture.confirm(owner, seed);
			Run run = SchemaFixture.run(owner, seed);
			rejectedInTransaction(FOREIGN_KEY, "delete from review where review_id = ?", seed.review());
			rejectedInTransaction(FOREIGN_KEY, "delete from assessment where run_id = ?", run.run());
			rejectedInTransaction(FOREIGN_KEY, "delete from response where response_id = ?", run.response());
		});
	}

	@Test
	void rejectsDuplicates() {
		rolledBack(() -> {
			Seed seed = SchemaFixture.seed(owner, "TEST-A");
			rejectedInTransaction(UNIQUE, """
					insert into rule (policy_id, control_code, clause, operator, target_value)
					values (?, 'USB', 'Section 4', 'EQ', 'BLOCKED')""", seed.policy());
			SchemaFixture.confirm(owner, seed);
			Run run = SchemaFixture.run(owner, seed);
			rejectedInTransaction(UNIQUE, """
					insert into officer (login_name, password_hash, role, active)
					values ('TEST-A', 'unusable', 'SECURITY_OFFICER', false)""");
			rejectedInTransaction(UNIQUE, """
					insert into assessment (review_id, run_no, assessed_at, passed_count)
					values (?, 1, now(), 5)""", seed.review());
			rejectedInTransaction(UNIQUE, """
					insert into finding (run_id, setting_id, effective_value, outcome)
					values (?, ?, 'BLOCKED', 'PASS')""", run.run(), run.settings().get("USB"));
			rejectedInTransaction(UNIQUE, """
					insert into correction (run_id, owner_team, due_date, instructions, status)
					values (?, 'IT', '2027-01-05', 'Again', 'OPEN')""", run.run());
			rejectedInTransaction(UNIQUE, """
					insert into response (correction_id, version, submitted_at, decision)
					values (?, 1, now(), 'PENDING')""", run.correction());
			String approve = "insert into approval (review_id, run_id, officer_id, approved_at) values (?, ?, ?, now())";
			long recheck = SchemaFixture.acceptAndRecheck(owner, seed, run, 2, SchemaFixture.COMPLIANT);
			owner.update(approve, seed.review(), recheck, seed.officer());
			rejectedInTransaction(UNIQUE, approve, seed.review(), recheck, seed.officer());
		});
	}

	@Test
	void rejectsInvalidValues() {
		rolledBack(() -> {
			Seed seed = SchemaFixture.seed(owner, "TEST-A");
			rejectedInTransaction(CHECK, "update officer set role = 'ADMIN' where officer_id = ?", seed.officer());
			rejectedInTransaction(CHECK, "update rule set target_value = '0' where rule_id = ?",
					seed.rules().get("LOCK"));
			rejectedInTransaction(CHECK, "update rule set target_value = 'ENABLED' where rule_id = ?",
					seed.rules().get("USB"));
			rejectedInTransaction(CHECK, "update review set status = 'DONE' where review_id = ?", seed.review());
			// The requirements must be confirmed before the review can move on.
			rejectedInTransaction(CHECK, "update review set status = 'APPROVED' where review_id = ?", seed.review());
			rejectedInTransaction(NOT_NULL, "update review set revision = null where review_id = ?", seed.review());

			SchemaFixture.confirm(owner, seed);
			Run run = SchemaFixture.run(owner, seed);
			rejectedInTransaction(CHECK, "update assessment set passed_count = 6 where run_id = ?", run.run());
			rejectedInTransaction(CHECK, "update finding set outcome = 'OK' where run_id = ?", run.run());
			rejectedInTransaction(CHECK, "update correction set status = 'DONE' where run_id = ?", run.run());
			rejectedInTransaction(CHECK, "update response set decision = 'MAYBE' where response_id = ?",
					run.response());
			rejectedInTransaction(CHECK,
					"update response set decision = 'RETURNED', return_reason = ' ' where response_id = ?",
					run.response());
			rejectedInTransaction(CHECK, "update evidence set blob_key = 'https://x' where evidence_id = ?",
					run.evidence());
			rejectedInTransaction(CHECK, """
					insert into audit_event (review_id, actor_type, action, occurred_at, outcome)
					values (?, 'OFFICER', 'APPROVED', now(), 'SUCCESS')""", seed.review());
			rejectedInTransaction(CHECK, """
					insert into audit_event (review_id, actor_type, action, occurred_at, outcome)
					values (?, 'EMPLOYEE', 'APPROVED', now(), 'SUCCESS')""", seed.review());
		});
	}

	@Test
	void rejectsReferencesToAnotherReview() {
		rolledBack(() -> {
			Seed a = SchemaFixture.seed(owner, "TEST-A");
			Seed b = SchemaFixture.seed(owner, "TEST-B");
			SchemaFixture.confirm(owner, a);
			SchemaFixture.confirm(owner, b);
			Run runA = SchemaFixture.run(owner, a);
			Run runB = SchemaFixture.run(owner, b);

			rejectedInTransaction(CHECK, "update review set policy_id = ? where review_id = ?", b.policy(),
					a.review());
			rejectedInTransaction(CHECK, "insert into setting (review_id, rule_id) values (?, ?)", a.review(),
					b.rules().get("USB"));
			rejectedInTransaction(CHECK, """
					insert into assessment (review_id, response_id, run_no, assessed_at, passed_count)
					values (?, ?, 2, now(), 5)""", a.review(), runB.response());
			rejectedInTransaction(CHECK, """
					insert into finding (run_id, setting_id, effective_value, outcome)
					values (?, ?, 'BLOCKED', 'PASS')""", runA.run(), runB.settings().get("USB"));
			rejectedInTransaction(CHECK, """
					insert into correction_item (correction_id, finding_id, requested_value)
					values (?, ?, 'BLOCKED')""", runA.correction(), runB.findings().get("USB"));
			// A control that passed cannot be sent for correction.
			rejectedInTransaction(CHECK, """
					insert into correction_item (correction_id, finding_id, requested_value)
					values (?, ?, 'BLOCKED')""", runA.correction(), runA.findings().get("MAIL"));
			rejectedInTransaction(CHECK, "update evidence set item_id = ? where evidence_id = ?", runB.item(),
					runA.evidence());
			rejectedInTransaction(FOREIGN_KEY,
					"insert into approval (review_id, run_id, officer_id, approved_at) values (?, ?, ?, now())",
					a.review(), runB.run(), a.officer());
		});
	}

	@Test
	void freezesHistory() {
		rolledBack(() -> {
			Seed seed = SchemaFixture.seed(owner, "TEST-A");
			long usbRule = seed.rules().get("USB");
			owner.update("update rule set target_value = 'ALLOWED' where rule_id = ?", usbRule);
			SchemaFixture.confirm(owner, seed);
			rejectedInTransaction(CHECK, "update rule set target_value = 'BLOCKED' where rule_id = ?", usbRule);
			rejectedInTransaction(CHECK, "update policy set version = '2' where policy_id = ?", seed.policy());

			Run run = SchemaFixture.run(owner, seed);
			rejectedInTransaction(CHECK, "update setting set observed_value = 'BLOCKED' where setting_id = ?",
					run.settings().get("USB"));
			owner.update("update response set decision = 'RETURNED', return_reason = 'Wrong device' where response_id = ?",
					run.response());
			rejectedInTransaction(CHECK,
					"update response set decision = 'ACCEPTED', return_reason = null where response_id = ?",
					run.response());
		});
	}

}
