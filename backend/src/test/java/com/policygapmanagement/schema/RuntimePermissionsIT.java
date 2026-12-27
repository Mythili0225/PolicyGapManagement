package com.policygapmanagement.schema;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.policygapmanagement.schema.SchemaFixture.Run;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Works as the runtime account. A second connection must see the seeded rows, so they are committed
 * under a unique tag. Cleanup deletes only the rows of that one review.
 */
class RuntimePermissionsIT extends SchemaTestSupport {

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

	@Test
	void canCarryOutAWholeReview() {
		app.update("update rule set clause = 'Section 4.1' where rule_id = ?", seed.rules().get("USB"));
		SchemaFixture.confirm(app, seed);
		Run first = appTransaction.execute(status -> SchemaFixture.run(app, seed));

		app.update("update response set decision = 'RETURNED', return_reason = 'Wrong device' where response_id = ?",
				first.response());
		long second = SchemaFixture.response(app, first.correction(), 2);
		long evidence = SchemaFixture.evidence(app, second, first.item(), seed.tag() + "/v2/usb.pdf");
		SchemaFixture.markReviewed(app, seed, evidence);
		long recheck = appTransaction.execute(status -> {
			SchemaFixture.accept(app, second);
			SchemaFixture.close(app, first.correction());
			return SchemaFixture.saveRun(app, seed, first.settings(), 2, second, SchemaFixture.COMPLIANT);
		});
		SchemaFixture.approve(app, seed, recheck);
		app.update("""
				insert into audit_event (review_id, officer_id, actor_type, action, occurred_at, outcome)
				values (?, ?, 'OFFICER', 'APPROVED', now(), 'SUCCESS')""", seed.review(), seed.officer());

		assertThat(app.queryForObject("select count(*) from finding where run_id = ?", Integer.class, first.run()))
			.isEqualTo(5);
		assertThat(app.queryForObject("select count(*) from response where correction_id = ?", Integer.class,
				first.correction()))
			.isEqualTo(2);
	}

	@Test
	void auditEventsAreAppendOnly() {
		app.update("""
				insert into audit_event (review_id, actor_type, action, occurred_at, outcome)
				values (?, 'SYSTEM', 'RUN_SAVED', now(), 'SUCCESS')""", seed.review());
		rejected(app, PERMISSION, "update audit_event set detail = 'changed' where review_id = ?", seed.review());
		rejected(app, PERMISSION, "delete from audit_event where review_id = ?", seed.review());
		rejected(app, PERMISSION, "truncate audit_event");
		assertThat(app.queryForObject("select count(*) from audit_event where review_id = ? and detail is null",
				Integer.class, seed.review()))
			.isEqualTo(1);
	}

	@Test
	void cannotRewriteHistoryOrPreloadedData() {
		SchemaFixture.confirm(app, seed);
		Run run = appTransaction.execute(status -> SchemaFixture.run(app, seed));
		rejected(app, PERMISSION, "update finding set outcome = 'PASS' where run_id = ?", run.run());
		rejected(app, PERMISSION, "update evidence set result = 'changed' where evidence_id = ?", run.evidence());
		rejected(app, PERMISSION, "update assessment set passed_count = 5 where run_id = ?", run.run());
		rejected(app, PERMISSION, "update review set officer_id = officer_id where review_id = ?", seed.review());
		rejected(app, PERMISSION, "update assignment set device_ref = 'x' where assignment_id = ?",
				seed.assignment());
		rejected(app, PERMISSION, """
				insert into officer (login_name, password_hash, role, active)
				values ('TEST-NEW', 'unusable', 'SECURITY_OFFICER', false)""");
	}

	@Test
	void hasNoRightsBeyondTheGrants() {
		assertThat(app.queryForList("""
				select relname from pg_class c
				where relnamespace = 'public'::regnamespace and relkind = 'r'
				  and has_table_privilege(c.oid, 'DELETE, TRUNCATE, REFERENCES, TRIGGER')""", String.class))
			.isEmpty();
		rejected(app, PERMISSION, "create table test_table (id int)");
		rejected(app, PERMISSION, "drop table audit_event");
		rejected(app, PERMISSION, "alter table audit_event disable trigger all");
		for (String sql : List.of("insert into flyway_schema_history select * from flyway_schema_history",
				"update flyway_schema_history set success = false", "delete from flyway_schema_history")) {
			rejected(app, PERMISSION, sql);
		}
	}

}
