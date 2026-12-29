package com.policygapmanagement.sampledata;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.policygapmanagement.PolicyGapManagementApplication;
import com.policygapmanagement.TemporaryDatabase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/** Uses its own temporary PostgreSQL container, never the local development database. */
class SampleDataIT {

	private static final List<String> TABLES = List.of("officer", "assignment", "policy", "rule", "review", "setting",
			"assessment", "finding", "correction", "correction_item", "response", "evidence", "evidence_review",
			"approval", "audit_event");

	private static final String DEMO_PASSWORD = UUID.randomUUID().toString();

	private static TemporaryDatabase database;

	private static JdbcTemplate owner;

	private static JdbcTemplate app;

	private static SampleDataRegistration registration;

	@BeforeAll
	static void createDatabase() throws Exception {
		database = new TemporaryDatabase();
		database.migrate("latest");
		owner = new JdbcTemplate(database.owner());
		app = new JdbcTemplate(database.app());
		registration = new SampleDataRegistration(database.owner());
	}

	@AfterAll
	static void removeDatabase() {
		if (database != null) {
			database.close();
		}
	}

	@BeforeEach
	void emptyTemporaryDatabase() {
		owner.execute("truncate " + String.join(", ", TABLES));
	}

	@Test
	void addsTheExpectedRowsAndKeepsOtherData() {
		owner.update("""
				insert into officer (login_name, password_hash, role, active)
				values ('other', 'unusable', 'SECURITY_OFFICER', false)""");
		List<Map<String, Object>> other = owner.queryForList("select * from officer");

		assertThat(registration.register(DEMO_PASSWORD)).isEqualTo(Map.of("officer", 1, "assignment", 2, "policy", 2,
				"rule", 10, "review", 2, "setting", 5, "assessment", 1, "finding", 5, "approval", 1, "audit_event", 3));

		assertThat(owner.queryForList("select * from officer where login_name = 'other'")).isEqualTo(other);
	}

	@Test
	void officerCanBeAuthenticatedBySpringSecurity() {
		registration.register(DEMO_PASSWORD);
		Map<String, Object> officer = app.queryForMap("select * from officer");
		assertThat(officer).containsEntry("login_name", "officer_demo")
			.containsEntry("role", "SECURITY_OFFICER")
			.containsEntry("active", true);
		String hash = (String) officer.get("password_hash");
		assertThat(hash).startsWith("{bcrypt}").doesNotContain(DEMO_PASSWORD);
		assertThat(PasswordEncoderFactories.createDelegatingPasswordEncoder().matches(DEMO_PASSWORD, hash)).isTrue();
	}

	@Test
	void namesAreStoredInBothLanguages() {
		registration.register(DEMO_PASSWORD);
		assertThat(app.queryForList("""
				select concat_ws('|', officer_name, officer_name_ja) from officer
				union all
				select concat_ws('|', client_ref, employee_name, employee_name_ja, project_name, project_name_ja)
				from assignment""", String.class))
			.containsExactlyInAnyOrder("Misaki Sato|佐藤 美咲", "Client A|Aoi Yamada|山田 葵|ERP Development|ERPシステム開発",
					"Client B|Arjun|アルジュン|Banking System|銀行システム開発");
	}

	@Test
	void clientAIsApprovedWithFivePasses() {
		registration.register(DEMO_PASSWORD);
		assertThat(app.queryForMap("""
				select employee_name, device_ref, a.project_ref, status, revision, run_no, passed_count
				from review join assignment a using (assignment_id) join assessment using (review_id)
				join approval using (review_id, run_id) where a.client_ref = 'Client A'"""))
			.isEqualTo(Map.of("employee_name", "Aoi Yamada", "device_ref", "PC-002", "project_ref", "PRJ-001",
					"status", "APPROVED", "revision", 3L, "run_no", 1, "passed_count", 5));
		assertThat(app.queryForList("""
				select control_code || ' ' || operator || ' ' || target_value || ' ' || effective_value || ' ' || outcome
				from finding join setting using (setting_id) join rule using (rule_id) order by clause""",
				String.class))
			.containsExactly("USB EQ ALLOWED ALLOWED PASS", "MAIL EQ BLOCKED BLOCKED PASS", "LOCK LTE 10 10 PASS",
					"DISK EQ ENABLED ENABLED PASS", "FIREWALL EQ ENABLED ENABLED PASS");
		// One event per command, at the time stored with the record it describes.
		assertThat(app.queryForList("""
				select actor_type || ' ' || action || ' ' || outcome from audit_event e join review using (review_id)
				join assessment using (review_id) join approval using (review_id)
				where e.officer_id = review.officer_id and occurred_at = case action
				    when 'POLICY_CONFIRMED' then confirmed_at when 'RUN_SAVED' then assessed_at else approved_at end
				  and created_at < confirmed_at and approved_at < now()
				order by occurred_at""", String.class))
			.containsExactly("OFFICER POLICY_CONFIRMED SUCCESS", "SYSTEM RUN_SAVED SUCCESS", "OFFICER APPROVED SUCCESS");
	}

	@Test
	void clientBIsReadyForManualReview() {
		registration.register(DEMO_PASSWORD);
		Map<String, Object> review = app.queryForMap("""
				select review_id, employee_name, device_ref, a.project_ref, status, revision, confirmed_at
				from review join assignment a using (assignment_id) where a.client_ref = 'Client B'""");
		assertThat(review).containsEntry("employee_name", "Arjun")
			.containsEntry("device_ref", "PC-001")
			.containsEntry("project_ref", "PRJ-002")
			.containsEntry("status", "REVIEW_REQUIREMENTS")
			.containsEntry("revision", 0L)
			.containsEntry("confirmed_at", null);
		for (String table : List.of("setting", "assessment", "approval", "audit_event")) {
			assertThat(app.queryForObject("select count(*) from " + table + " where review_id = ?", Integer.class,
					review.get("review_id")))
				.as(table)
				.isZero();
		}
		for (String table : List.of("correction", "correction_item", "response", "evidence", "evidence_review")) {
			assertThat(app.queryForObject("select count(*) from " + table, Integer.class)).as(table).isZero();
		}
	}

	@Test
	void clientBObservationsGiveTwoPassesAndThreeGaps() throws IOException {
		registration.register(DEMO_PASSWORD);
		JsonNode values = JsonMapper.shared()
			.readTree(new ClassPathResource("sample-data/client-b-observations.json").getInputStream())
			.get("values");
		Map<String, Boolean> passes = new LinkedHashMap<>();
		app.query("""
				select control_code, operator, target_value from rule join policy using (policy_id)
				where client_ref = 'Client B' order by clause""", row -> {
			String observed = values.get(row.getString(1)).asString();
			passes.put(row.getString(1),
					row.getString(2).equals("LTE")
							? Integer.parseInt(observed) <= Integer.parseInt(row.getString(3))
							: observed.equals(row.getString(3)));
		});
		assertThat(values.size()).isEqualTo(5);
		assertThat(passes)
			.isEqualTo(Map.of("USB", false, "MAIL", false, "LOCK", false, "DISK", true, "FIREWALL", true));
	}

	@Test
	void repeatingChangesNothingEvenAfterTheReviewHasProgressed() {
		registration.register(DEMO_PASSWORD);
		// The officer edits a draft rule, confirms, and saves an incomplete draft.
		app.update("""
				update rule set target_value = '4' where control_code = 'LOCK'
				and policy_id = (select policy_id from policy where client_ref = 'Client B')""");
		app.update("""
				update review set status = 'READY_TO_ASSESS', confirmed_at = now(), revision = revision + 1
				where status = 'REVIEW_REQUIREMENTS'""");
		app.update("""
				insert into setting (review_id, rule_id, observed_value)
				select review_id, rule_id, '15' from review join rule using (policy_id)
				where status = 'READY_TO_ASSESS' and control_code = 'LOCK'""");
		Map<String, Object> before = contents();

		assertThat(registration.register("a-different-password")).isEmpty();
		assertThat(registration.register(null)).isEmpty();

		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void simultaneousRegistrationsAddTheDataOnce() {
		CompletableFuture<Map<String, Integer>> first = CompletableFuture
			.supplyAsync(() -> registration.register(DEMO_PASSWORD));
		CompletableFuture<Map<String, Integer>> second = CompletableFuture
			.supplyAsync(() -> registration.register(DEMO_PASSWORD));
		assertThat(List.of(first.join().size(), second.join().size())).containsExactlyInAnyOrder(0, 10);
		assertThat(owner.queryForObject("select count(*) from review", Integer.class)).isEqualTo(2);
	}

	@Test
	void failureRollsBackEverything() {
		// Blocks Client B, which is added after the officer and the approved Client A review.
		owner.update("""
				insert into policy (client_ref, project_ref, version, effective_date)
				values ('Client B', 'PRJ-002', 'CNT-002 v1', '2026-01-01')""");
		Map<String, Object> before = contents();
		assertThatIllegalStateException().isThrownBy(() -> registration.register(DEMO_PASSWORD))
			.withMessageContaining("Nothing was changed")
			.withStackTraceContaining("uq_policy_version");
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void unusablePasswordRegistersNothing() {
		Map<String, Object> before = contents();
		for (String password : new String[] { null, "", "elevenchars", "あ".repeat(25) }) {
			assertThatIllegalStateException().isThrownBy(() -> registration.register(password))
				.withMessageContaining("needs a password");
		}
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void resetChangesOnlyTheDemoPassword() {
		registration.register(DEMO_PASSWORD);
		owner.update("""
				insert into officer (login_name, password_hash, role, active)
				values ('other', 'unusable', 'SECURITY_OFFICER', false)""");
		Map<String, Object> before = contents();
		String oldHash = demoHash();
		String newPassword = UUID.randomUUID().toString();

		ResetDemoPassword.reset(database.owner(), newPassword);

		String newHash = demoHash();
		assertThat(newHash).startsWith("{bcrypt}").doesNotContain(newPassword);
		assertThat(PasswordEncoderFactories.createDelegatingPasswordEncoder().matches(newPassword, newHash)).isTrue();
		assertThat(PasswordEncoderFactories.createDelegatingPasswordEncoder().matches(DEMO_PASSWORD, newHash))
			.isFalse();
		// With the old hash put back, every row of every table is as before.
		owner.update("update officer set password_hash = ? where login_name = 'officer_demo'", oldHash);
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void resetRefusesAnUnusableOrUnchangedPassword() {
		registration.register(DEMO_PASSWORD);
		Map<String, Object> before = contents();
		for (String password : new String[] { null, "", "elevenchars", "あ".repeat(25), DEMO_PASSWORD }) {
			assertThatIllegalStateException().isThrownBy(() -> ResetDemoPassword.reset(database.owner(), password))
				.withMessageNotContaining(DEMO_PASSWORD);
		}
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void resetNeedsARegisteredOfficer() {
		assertThatIllegalStateException().isThrownBy(() -> ResetDemoPassword.reset(database.owner(), DEMO_PASSWORD))
			.withMessageContaining("not registered");
		assertThat(owner.queryForObject("select count(*) from officer", Integer.class)).isZero();
	}

	@Test
	void startingTheApplicationAddsNoData() {
		Map<String, Object> before = contents();
		try (ConfigurableApplicationContext application = new SpringApplicationBuilder(
				PolicyGapManagementApplication.class)
			.run("--server.port=0", "--DB_URL=" + database.url(), "--DB_APP_USERNAME=policygap_app",
					"--DB_APP_PASSWORD=" + database.appPassword, "--DB_MIGRATION_USERNAME=policygap_migrator",
					"--DB_MIGRATION_PASSWORD=" + database.migrationPassword, "--DEMO_OFFICER_PASSWORD=" + DEMO_PASSWORD)) {
			assertThat(application.isRunning()).isTrue();
			assertThat(application.getBeanNamesForType(SampleDataRegistration.class)).isEmpty();
		}
		assertThat(contents()).isEqualTo(before);
		assertThat(owner.queryForObject("select count(*) from officer", Integer.class)).isZero();
	}

	private static String demoHash() {
		return owner.queryForObject("select password_hash from officer where login_name = 'officer_demo'",
				String.class);
	}

	/** Every row of every business table. */
	private static Map<String, Object> contents() {
		Map<String, Object> contents = new LinkedHashMap<>();
		TABLES.forEach(table -> contents.put(table, owner.queryForList("select * from " + table + " order by 1")));
		return contents;
	}

}
