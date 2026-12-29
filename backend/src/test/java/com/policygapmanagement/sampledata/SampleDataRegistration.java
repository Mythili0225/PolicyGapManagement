package com.policygapmanagement.sampledata;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.transaction.support.TransactionTemplate;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.OfficerRole;
import com.policygapmanagement.common.ReviewStatus;

/**
 * Adds the fictional demo records that are missing. Never changes or deletes an existing row, apart from
 * taking its own new Client A review through its steps.
 *
 * <p>
 * Uses the account that owns the tables, because the application may not add officers, assignments, policies or
 * reviews. Everything happens in one transaction.
 */
public final class SampleDataRegistration {

	static final String LOGIN_NAME = "officer_demo";

	private static final Client CLIENT_A = new Client("Client A", "PRJ-001", "ERP Development", "ERPシステム開発",
			"EMP-002", "Aoi Yamada", "山田 葵", "PC-002", LocalDate.of(2026, 12, 1), "CNT-001 v1", LocalDate.of(2026, 11, 1),
			targets("ALLOWED", "BLOCKED", "10", "ENABLED", "ENABLED"));

	private static final Client CLIENT_B = new Client("Client B", "PRJ-002", "Banking System", "銀行システム開発",
			"EMP-001", "Arjun", "アルジュン", "PC-001", LocalDate.of(2027, 1, 12), "CNT-002 v1", LocalDate.of(2026, 12, 1),
			targets("BLOCKED", "BLOCKED", "5", "ENABLED", "ENABLED"));

	private final JdbcTemplate jdbc;

	private final TransactionTemplate transaction;

	/** Dates are fixed, because a later registration finds existing records by them. */
	private record Client(String client, String projectRef, String project, String projectJa, String employeeRef,
			String employee, String employeeJa, String device, LocalDate startDate, String version,
			LocalDate effectiveDate, Map<ControlCode, String> targets) {
	}

	public SampleDataRegistration(DataSource dataSource) {
		this.jdbc = new JdbcTemplate(dataSource);
		this.transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));
	}

	/**
	 * Returns the number of rows added to each table. Empty if everything was already registered.
	 * @param password only used, and only required, if the officer does not exist yet
	 */
	public Map<String, Integer> register(String password) {
		Map<String, Integer> added = new LinkedHashMap<>();
		try {
			transaction.executeWithoutResult(status -> register(password, added));
		}
		catch (DuplicateKeyException ex) {
			throw new IllegalStateException("An existing record conflicts with the sample data. Nothing was changed.",
					ex);
		}
		return added;
	}

	private void register(String password, Map<String, Integer> added) {
		if (!jdbc.queryForObject("""
				select exists (select 1 from information_schema.columns
				    where table_schema = 'public' and table_name = 'officer' and column_name = 'officer_name')""",
				Boolean.class)) {
			throw new IllegalStateException("Migration V7 is missing. Start the backend once to apply it.");
		}
		// Two registrations at the same time take turns.
		jdbc.execute("select pg_advisory_xact_lock(hashtextextended('sample-data', 0))");

		long officer = officer(password, added);
		if (!isRegistered(CLIENT_A)) {
			approve(addReview(CLIENT_A, officer, OffsetDateTime.parse("2026-11-16T09:00:00+09:00"), added), officer,
					added);
		}
		if (!isRegistered(CLIENT_B)) {
			addReview(CLIENT_B, officer, OffsetDateTime.now(), added);
		}
	}

	private long officer(String password, Map<String, Integer> added) {
		List<Long> existing = jdbc.queryForList("select officer_id from officer where login_name = ?", Long.class,
				LOGIN_NAME);
		if (!existing.isEmpty()) {
			return existing.getFirst();
		}
		return insert(added, "officer", """
				insert into officer (login_name, officer_name, officer_name_ja, password_hash, role, active)
				values (?, 'Misaki Sato', '佐藤 美咲', ?, ?, true) returning officer_id""", LOGIN_NAME,
				hash(password), OfficerRole.SECURITY_OFFICER.name());
	}

	/** Returns the BCrypt hash of a password that is long enough. */
	static String hash(String password) {
		// BCrypt reads at most 72 bytes.
		if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new IllegalStateException(
					LOGIN_NAME + " needs a password of at least 12 characters and at most 72 bytes.");
		}
		return PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(password);
	}

	private boolean isRegistered(Client client) {
		return jdbc.queryForObject("""
				select exists (
				    select 1 from review
				    join assignment using (assignment_id)
				    join policy using (policy_id)
				    where employee_ref = ? and device_ref = ? and start_date = ?
				      and assignment.client_ref = ? and assignment.project_ref = ? and version = ?)""", Boolean.class,
				client.employeeRef(), client.device(), client.startDate(), client.client(), client.projectRef(),
				client.version());
	}

	private long addReview(Client client, long officer, OffsetDateTime createdAt, Map<String, Integer> added) {
		long assignment = insert(added, "assignment", """
				insert into assignment (employee_ref, employee_name, employee_name_ja, device_ref, client_ref,
				    project_ref, project_name, project_name_ja, start_date)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?) returning assignment_id""", client.employeeRef(),
				client.employee(), client.employeeJa(), client.device(), client.client(), client.projectRef(),
				client.project(), client.projectJa(), client.startDate());
		long policy = insert(added, "policy", """
				insert into policy (client_ref, project_ref, version, effective_date)
				values (?, ?, ?, ?) returning policy_id""", client.client(), client.projectRef(), client.version(),
				client.effectiveDate());
		client.targets().forEach((control, target) -> {
			boolean lock = control == ControlCode.LOCK;
			insert(added, "rule", """
					insert into rule (policy_id, control_code, clause, operator, target_value, unit)
					values (?, ?, ?, ?, ?, ?) returning rule_id""", policy, control.name(),
					"§4." + (control.ordinal() + 1), lock ? "LTE" : "EQ", target, lock ? "min" : null);
		});
		return insert(added, "review", """
				insert into review (assignment_id, policy_id, officer_id, status, created_at)
				values (?, ?, ?, ?, ?) returning review_id""", assignment, policy, officer,
				ReviewStatus.REVIEW_REQUIREMENTS.name(), createdAt);
	}

	/** Takes the Client A review through the same three commands as the officer, one revision each. */
	private void approve(long review, long officer, Map<String, Integer> added) {
		OffsetDateTime confirmedAt = OffsetDateTime.parse("2026-11-17T10:00:00+09:00");
		OffsetDateTime assessedAt = confirmedAt.plusMinutes(15);
		OffsetDateTime approvedAt = confirmedAt.plusMinutes(30);

		jdbc.update("update review set status = ?, confirmed_at = ?, revision = revision + 1 where review_id = ?",
				ReviewStatus.READY_TO_ASSESS.name(), confirmedAt, review);
		audit(added, review, officer, ActorType.OFFICER, AuditAction.POLICY_CONFIRMED, confirmedAt,
				"Sample data. Agreement CNT-001 v1.");

		long run = insert(added, "assessment", """
				insert into assessment (review_id, run_no, assessed_at, passed_count)
				values (?, 1, ?, 5) returning run_id""", review, assessedAt);
		// Every recorded value equals its target, including the 10-minute screen lock.
		CLIENT_A.targets().forEach((control, value) -> {
			long setting = insert(added, "setting", """
					insert into setting (review_id, rule_id, observed_value, source, observed_at)
					select review_id, rule_id, ?, 'IT sample', ? from review join rule using (policy_id)
					where review_id = ? and control_code = ? returning setting_id""", value,
					confirmedAt.minusHours(1), review, control.name());
			insert(added, "finding", """
					insert into finding (run_id, setting_id, effective_value, outcome)
					values (?, ?, ?, ?) returning finding_id""", run, setting, value, FindingOutcome.PASS.name());
		});
		changeStatus(review, ReviewStatus.READY_FOR_APPROVAL);
		// The mockup shows assessments as system actions. The officer who started it is kept too.
		audit(added, review, officer, ActorType.SYSTEM, AuditAction.RUN_SAVED, assessedAt,
				"Sample data. Run 1, 5 of 5 passed.");

		insert(added, "approval", """
				insert into approval (review_id, run_id, officer_id, approved_at)
				values (?, ?, ?, ?) returning review_id""", review, run, officer, approvedAt);
		changeStatus(review, ReviewStatus.APPROVED);
		audit(added, review, officer, ActorType.OFFICER, AuditAction.APPROVED, approvedAt, "Sample data. Run 1.");
	}

	private void changeStatus(long review, ReviewStatus status) {
		jdbc.update("update review set status = ?, revision = revision + 1 where review_id = ?", status.name(), review);
	}

	private void audit(Map<String, Integer> added, long review, long officer, ActorType actor, AuditAction action,
			OffsetDateTime occurredAt, String detail) {
		insert(added, "audit_event", """
				insert into audit_event (review_id, officer_id, actor_type, action, occurred_at, outcome, detail)
				values (?, ?, ?, ?, ?, ?, ?) returning event_id""", review, officer, actor.name(), action.name(),
				occurredAt, AuditOutcome.SUCCESS.name(), detail);
	}

	private long insert(Map<String, Integer> added, String table, String sql, Object... args) {
		long id = jdbc.queryForObject(sql, Long.class, args);
		added.merge(table, 1, Integer::sum);
		return id;
	}

	private static Map<ControlCode, String> targets(String usb, String mail, String lock, String disk,
			String firewall) {
		Map<ControlCode, String> targets = new LinkedHashMap<>();
		targets.put(ControlCode.USB, usb);
		targets.put(ControlCode.MAIL, mail);
		targets.put(ControlCode.LOCK, lock);
		targets.put(ControlCode.DISK, disk);
		targets.put(ControlCode.FIREWALL, firewall);
		return targets;
	}

}
