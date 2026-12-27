package com.policygapmanagement.schema;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

/** Builds fictional reviews. Every value is marked with a tag so test rows are recognizable. */
final class SchemaFixture {

	static final Map<String, String> TARGETS = values("BLOCKED", "BLOCKED", "5", "ENABLED", "ENABLED");

	/** Meets every target. */
	static final Map<String, String> COMPLIANT = TARGETS;

	/** Fails USB only. */
	static final Map<String, String> USB_GAP = values("ALLOWED", "BLOCKED", "5", "ENABLED", "ENABLED");

	private SchemaFixture() {
	}

	/** Rows that exist before the application is used. */
	record Seed(String tag, long officer, long assignment, long policy, Map<String, Long> rules, long review) {
	}

	/** Rows the application adds: a failed first run and a pending response for the USB gap. */
	record Run(Map<String, Long> settings, long run, Map<String, Long> findings, long correction, long item,
			long response, long evidence) {
	}

	static Map<String, String> values(String usb, String mail, String lock, String disk, String firewall) {
		Map<String, String> values = new LinkedHashMap<>();
		values.put("USB", usb);
		values.put("MAIL", mail);
		values.put("LOCK", lock);
		values.put("DISK", disk);
		values.put("FIREWALL", firewall);
		return values;
	}

	static long insert(JdbcTemplate jdbc, String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	static Seed seed(JdbcTemplate jdbc, String tag) {
		long officer = insert(jdbc, """
				insert into officer (login_name, password_hash, role, active)
				values (?, 'unusable', 'SECURITY_OFFICER', false) returning officer_id""", tag);
		long policy = insert(jdbc, """
				insert into policy (client_ref, project_ref, version, effective_date)
				values (?, 'PRJ', '1', '2026-12-01') returning policy_id""", tag);
		Map<String, Long> rules = new LinkedHashMap<>();
		TARGETS.forEach((control, target) -> rules.put(control, insert(jdbc, """
				insert into rule (policy_id, control_code, clause, operator, target_value)
				values (?, ?, 'Section 4', ?, ?) returning rule_id""", policy, control,
				control.equals("LOCK") ? "LTE" : "EQ", target)));
		return review(jdbc, tag, tag, officer, policy, rules);
	}

	/** A second assignment reviewed against the same policy. */
	static Seed sharePolicy(JdbcTemplate jdbc, Seed seed) {
		return review(jdbc, seed.tag(), seed.tag() + "2", seed.officer(), seed.policy(), seed.rules());
	}

	private static Seed review(JdbcTemplate jdbc, String tag, String employee, long officer, long policy,
			Map<String, Long> rules) {
		long assignment = insert(jdbc, """
				insert into assignment (employee_ref, employee_name, device_ref, client_ref, project_ref, start_date)
				values (?, 'Test Employee', 'PC-TEST', ?, 'PRJ', '2027-01-01') returning assignment_id""", employee,
				tag);
		long review = insert(jdbc, """
				insert into review (assignment_id, policy_id, officer_id, status, created_at)
				values (?, ?, ?, 'REVIEW_REQUIREMENTS', now()) returning review_id""", assignment, policy, officer);
		return new Seed(tag, officer, assignment, policy, rules, review);
	}

	static void confirm(JdbcTemplate jdbc, Seed seed) {
		jdbc.update("""
				update review set status = 'READY_TO_ASSESS', confirmed_at = now(), revision = revision + 1
				where review_id = ?""", seed.review());
	}

	static Map<String, Long> settings(JdbcTemplate jdbc, Seed seed, Map<String, String> values) {
		Map<String, Long> settings = new LinkedHashMap<>();
		values.forEach((control, value) -> settings.put(control, insert(jdbc, """
				insert into setting (review_id, rule_id, observed_value, source, observed_at)
				values (?, ?, ?, 'Test inventory', now()) returning setting_id""", seed.review(),
				seed.rules().get(control), value)));
		return settings;
	}

	/** Saves a run with its five findings. The caller must provide a transaction. */
	static long saveRun(JdbcTemplate jdbc, Seed seed, Map<String, Long> settings, int runNo, Long response,
			Map<String, String> values) {
		long passed = values.keySet().stream().filter(control -> passes(control, values)).count();
		long run = insert(jdbc, """
				insert into assessment (review_id, response_id, run_no, assessed_at, passed_count)
				values (?, ?, ?, now(), ?) returning run_id""", seed.review(), response, runNo, passed);
		values.forEach((control, value) -> finding(jdbc, run, settings.get(control), value,
				passes(control, values) ? "PASS" : "GAP"));
		return run;
	}

	static void finding(JdbcTemplate jdbc, long run, long setting, String value, String outcome) {
		jdbc.update("insert into finding (run_id, setting_id, effective_value, outcome) values (?, ?, ?, ?)", run,
				setting, value, outcome);
	}

	/** Saves a failed first run, its correction and a pending response. The caller must provide a transaction. */
	static Run run(JdbcTemplate jdbc, Seed seed) {
		Map<String, Long> settings = settings(jdbc, seed, USB_GAP);
		return correct(jdbc, seed, settings, saveRun(jdbc, seed, settings, 1, null, USB_GAP));
	}

	/** Requests a correction for the USB gap of a run and adds a pending response with evidence. */
	static Run correct(JdbcTemplate jdbc, Seed seed, Map<String, Long> settings, long run) {
		Map<String, Long> findings = new LinkedHashMap<>();
		settings.forEach((control, setting) -> findings.put(control, jdbc.queryForObject(
				"select finding_id from finding where run_id = ? and setting_id = ?", Long.class, run, setting)));
		long correction = insert(jdbc, """
				insert into correction (run_id, owner_team, due_date, instructions, status)
				values (?, 'IT', '2027-01-05', 'Block USB storage.', 'OPEN') returning correction_id""", run);
		long item = insert(jdbc, """
				insert into correction_item (correction_id, finding_id, requested_value)
				values (?, ?, 'BLOCKED') returning item_id""", correction, findings.get("USB"));
		long response = response(jdbc, correction, 1);
		long evidence = evidence(jdbc, response, item, seed.tag() + "/" + run + "/v1/usb.pdf");
		return new Run(settings, run, findings, correction, item, response, evidence);
	}

	static long response(JdbcTemplate jdbc, long correction, int version) {
		return insert(jdbc, """
				insert into response (correction_id, version, submitted_at, decision)
				values (?, ?, now(), 'PENDING') returning response_id""", correction, version);
	}

	static long evidence(JdbcTemplate jdbc, long response, long item, String blobKey) {
		return evidence(jdbc, response, item, blobKey, "PC-TEST");
	}

	static long evidence(JdbcTemplate jdbc, long response, long item, String blobKey, String device) {
		return insert(jdbc, """
				insert into evidence (response_id, item_id, device_ref, tester, tested_at, procedure,
				    observed_value, result, blob_key)
				values (?, ?, ?, 'Test IT', now(), 'Simulated write', 'BLOCKED', 'Denied', ?)
				returning evidence_id""", response, item, device, blobKey);
	}

	static void markReviewed(JdbcTemplate jdbc, Seed seed, long evidence) {
		jdbc.update("insert into evidence_review (evidence_id, officer_id, opened_at) values (?, ?, now())", evidence,
				seed.officer());
		jdbc.update("update evidence_review set reviewed_at = now() where evidence_id = ?", evidence);
	}

	static void accept(JdbcTemplate jdbc, long response) {
		jdbc.update("update response set decision = 'ACCEPTED' where response_id = ?", response);
	}

	static void close(JdbcTemplate jdbc, long correction) {
		jdbc.update("update correction set status = 'CLOSED' where correction_id = ?", correction);
	}

	/** Accepts reviewed evidence and saves the next run. The caller must provide a transaction. */
	static long acceptAndRecheck(JdbcTemplate jdbc, Seed seed, Run run, int runNo, Map<String, String> values) {
		markReviewed(jdbc, seed, run.evidence());
		accept(jdbc, run.response());
		close(jdbc, run.correction());
		return saveRun(jdbc, seed, run.settings(), runNo, run.response(), values);
	}

	static void approve(JdbcTemplate jdbc, Seed seed, long run) {
		jdbc.update("insert into approval (review_id, run_id, officer_id, approved_at) values (?, ?, ?, now())",
				seed.review(), run, seed.officer());
	}

	/** Deletes only the rows built from this seed, including reviews that share its policy. */
	static void delete(JdbcTemplate owner, Seed seed) {
		String reviews = "(select review_id from review where policy_id = ?)";
		String runs = "(select run_id from assessment where review_id in " + reviews + ")";
		String corrections = "(select correction_id from correction where run_id in " + runs + ")";
		String responses = "(select response_id from response where correction_id in " + corrections + ")";
		for (String sql : List.of("delete from audit_event where review_id in " + reviews,
				"delete from approval where review_id in " + reviews,
				"delete from evidence_review where evidence_id in (select evidence_id from evidence where response_id in "
						+ responses + ")",
				"delete from evidence where response_id in " + responses,
				"delete from correction_item where correction_id in " + corrections,
				"delete from finding where run_id in " + runs,
				"update assessment set response_id = null where review_id in " + reviews,
				"delete from response where correction_id in " + corrections,
				"delete from correction where run_id in " + runs, "delete from assessment where review_id in " + reviews,
				"delete from setting where review_id in " + reviews, "delete from review where policy_id = ?",
				"delete from rule where policy_id = ?", "delete from policy where policy_id = ?")) {
			owner.update(sql, seed.policy());
		}
		owner.update("delete from assignment where client_ref = ?", seed.tag());
		owner.update("delete from officer where officer_id = ?", seed.officer());
	}

	private static boolean passes(String control, Map<String, String> values) {
		return control.equals("LOCK") ? Integer.parseInt(values.get(control)) <= 5
				: TARGETS.get(control).equals(values.get(control));
	}

}
