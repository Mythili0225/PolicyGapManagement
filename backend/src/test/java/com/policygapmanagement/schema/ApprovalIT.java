package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

import com.policygapmanagement.Browser;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;

/** Approves devices (A14) over HTTP. */
class ApprovalIT extends ReviewApiTestSupport {

	private static final List<String> ALL_CHECKS = List.of("REQUIREMENTS_CONFIRMED", "CONTROLS_PASSED",
			"CORRECTIONS_CLOSED", "EVIDENCE_REVIEWED");

	private Browser browser;

	private Seed seed;

	private OfficerActions actions;

	@BeforeEach
	void signIn() throws Exception {
		browser = signedIn("test_officer");
	}

	/** Three gaps, corrected and accepted. Waits for the approval at revision 10. */
	private void corrected() throws Exception {
		seed = review("Client B", "PC-001");
		actions = new OfficerActions(browser, owner, seed.review());
		firstRun(seed, CorrectionIT.CLIENT_B);
		actions.correctEverything();
	}

	/** Passed at the first attempt. */
	private void compliant() {
		seed = review("Client A", "PC-002");
		actions = new OfficerActions(browser, owner, seed.review());
		firstRun(seed, SchemaFixture.COMPLIANT);
		status("READY_FOR_APPROVAL");
	}

	// Success

	/** AC-12 */
	@Test
	void approvesACorrectedDevice() throws Exception {
		corrected();
		Map<String, Object> before = contents();
		long run = actions.latestRun();
		JsonNode waiting = detail();
		assertThat(waiting.get("approval").isNull()).isTrue();
		assertThat(passed(waiting)).isEqualTo(ALL_CHECKS);
		assertThat(waiting.at("/initialRun/passedCount").asInt()).isEqualTo(2);
		assertThat(waiting.at("/latestRun/passedCount").asInt()).isEqualTo(5);
		assertThat(waiting.get("acceptedEvidence").findValuesAsString("previousValue")).containsExactly("ALLOWED",
				"ALLOWED", "15");
		Instant start = Instant.now().minusMillis(1);

		browser.ifMatch = actions.etag();
		// Who and when never come from the request.
		HttpResponse<String> response = send("{\"runId\":" + run
				+ ",\"confirmed\":true,\"officerId\":999,\"approvedAt\":\"2020-01-01T00:00:00Z\",\"status\":\"X\"}");
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		JsonNode answer = json(response);
		assertThat(answer.propertyNames()).containsExactly("reviewId", "status", "revision", "runId", "approvedBy",
				"approvedAt");
		assertThat(answer.get("reviewId").asLong()).isEqualTo(seed.review());
		assertThat(answer.get("status").asString()).isEqualTo("APPROVED");
		assertThat(answer.get("revision").asLong()).isEqualTo(revision(waiting) + 1);
		assertThat(answer.get("runId").asLong()).isEqualTo(run);
		assertThat(Instant.parse(answer.get("approvedAt").asString())).isBetween(start, Instant.now());

		assertThat(owner.queryForMap("select review_id, run_id, officer_id from approval"))
			.isEqualTo(Map.of("review_id", seed.review(), "run_id", run, "officer_id", officer));
		assertThat(owner.queryForObject("select count(*) from approval where approved_at = ?::timestamptz",
				Integer.class, answer.get("approvedAt").asString()))
			.isEqualTo(1);
		assertThat(approvalEvents()).containsExactly("OFFICER " + officer + " SUCCESS Run 2. 5 of 5 passed.");
		assertThat(owner.queryForObject("""
				select a.approved_at = e.occurred_at from approval a join audit_event e using (review_id)
				where e.action = 'APPROVED'""", Boolean.class))
			.isTrue();
		// Only the review, the approval and the history change.
		Map<String, Object> after = contents();
		for (String table : before.keySet()) {
			if (!List.of("review", "approval", "audit_event").contains(table)) {
				assertThat(after.get(table)).as(table).isEqualTo(before.get(table));
			}
		}

		JsonNode approved = detail();
		assertThat(approved.at("/approval/runId").asLong()).isEqualTo(run);
		assertThat(approved.at("/approval/approvedBy")).isEqualTo(answer.get("approvedBy"));
		assertThat(approved.at("/approval/approvedAt")).isEqualTo(answer.get("approvedAt"));
		assertThat(approved.get("revision")).isEqualTo(answer.get("revision"));
	}

	@Test
	void approvesADeviceThatNeededNoCorrection() throws Exception {
		compliant();
		JsonNode waiting = detail();
		assertThat(passed(waiting)).isEqualTo(ALL_CHECKS);
		assertThat(waiting.get("initialRun")).isEqualTo(waiting.get("latestRun"));
		assertThat(waiting.get("acceptedEvidence").isEmpty()).isTrue();
		assertThat(actions.approve().statusCode()).isEqualTo(201);
		assertThat(approvalEvents()).containsExactly("OFFICER " + officer + " SUCCESS Run 1. 5 of 5 passed.");
	}

	/** Two rounds of corrections. The evidence of both counts. */
	@Test
	void approvesAfterASecondCorrection() throws Exception {
		seed = review("Client B", "PC-001");
		actions = new OfficerActions(browser, owner, seed.review());
		firstRun(seed, CorrectionIT.CLIENT_B);
		actions.accept(actions.respond(actions.request("First."), "LOCK_6"));
		long second = actions.latestRun();
		assertRefused(second);
		long request = actions.request("Second.");
		assertThat(passed(detail())).containsExactly("REQUIREMENTS_CONFIRMED");
		actions.accept(actions.respond(request, "ALL_FIXED"));
		JsonNode detail = detail();
		assertThat(detail.at("/initialRun/passedCount").asInt()).isEqualTo(2);
		assertThat(detail.get("acceptedEvidence").findValuesAsString("controlCode")).containsExactly("USB", "MAIL",
				"LOCK", "LOCK");
		// The run the officer looked at before is not the latest any more.
		assertRefused(second);
		assertThat(actions.approve().statusCode()).isEqualTo(201);
	}

	/** The dashboard after approving Client B, next to an approved Client A. */
	@Test
	void updatesTheDashboard() throws Exception {
		approve(review("Client A", "PC-002"));
		corrected();
		assertThat(json(browser.send("GET", "/api/v1/reviews", null)).get("counts").toString()).isEqualTo(
				"{\"totalDevices\":2,\"pendingReviews\":1,\"approvedDevices\":1,\"openGaps\":0}");
		assertThat(actions.approve().statusCode()).isEqualTo(201);
		assertThat(json(browser.send("GET", "/api/v1/reviews", null)).get("counts").toString()).isEqualTo(
				"{\"totalDevices\":2,\"pendingReviews\":0,\"approvedDevices\":2,\"openGaps\":0}");
	}

	// Refusals

	@ParameterizedTest
	@ValueSource(strings = { "REVIEW_REQUIREMENTS", "READY_TO_ASSESS", "EVIDENCE_NEEDED", "GAPS_FOUND", "IN_PROGRESS",
			"REVIEW_EVIDENCE", "APPROVED" })
	void requiresAReviewThatWaitsForApproval(String status) throws Exception {
		compliant();
		if (status.equals("REVIEW_REQUIREMENTS")) {
			// The status and the confirmation always go together, so this one needs a fresh review.
			seed = review("Client C", "PC-003");
			long otherRun = actions.latestRun();
			actions = new OfficerActions(browser, owner, seed.review());
			assertThat(passed(detail())).isEmpty();
			assertRefused(otherRun);
			return;
		}
		status(status);
		assertRefused(actions.latestRun());
	}

	@Test
	void requiresAnExplicitConfirmationOfTheLatestRun() throws Exception {
		compliant();
		long run = actions.latestRun();
		browser.ifMatch = actions.etag();
		assertUnchanged(() -> {
			for (String body : List.of("{}", "{\"runId\":" + run + "}", "{\"runId\":" + run + ",\"confirmed\":null}",
					"{\"runId\":" + run + ",\"confirmed\":false}", "{\"confirmed\":true}",
					"{\"runId\":" + (run + 1) + ",\"confirmed\":true}")) {
				assertError(send(body), 409, "STATE", "M08");
			}
			for (String body : new String[] { "{", "[]", null }) {
				assertError(send(body), 422, "REQUEST", "M06");
			}
		});
	}

	/** The status alone is not trusted. Each case reports the check that fails. */
	@Test
	void refusesRemainingGaps() throws Exception {
		seed = review("Client B", "PC-001");
		actions = new OfficerActions(browser, owner, seed.review());
		firstRun(seed, SchemaFixture.USB_GAP);
		status("READY_FOR_APPROVAL");
		assertThat(passed(detail())).containsExactly("REQUIREMENTS_CONFIRMED", "CORRECTIONS_CLOSED");
		assertRefused(actions.latestRun());
	}

	@Test
	void refusesUnverifiedResults() throws Exception {
		compliant();
		// The database refuses such a run when it is saved, so the test changes it afterwards.
		withoutTriggers(() -> owner
			.update("update finding set outcome = 'UNVERIFIED' where finding_id = (select min(finding_id) from finding)"));
		assertThat(passed(detail())).doesNotContain("CONTROLS_PASSED");
		assertRefused(actions.latestRun());
		withoutTriggers(() -> owner.update("delete from finding where outcome = 'UNVERIFIED'"));
		assertThat(passed(detail())).doesNotContain("CONTROLS_PASSED");
		assertRefused(actions.latestRun());
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"update correction set status = 'OPEN' | REQUIREMENTS_CONFIRMED,CONTROLS_PASSED",
			"update response set decision = 'PENDING' | REQUIREMENTS_CONFIRMED,CONTROLS_PASSED,CORRECTIONS_CLOSED",
			"update response set decision = 'RETURNED', return_reason = 'x' | REQUIREMENTS_CONFIRMED,CONTROLS_PASSED,CORRECTIONS_CLOSED",
			"update evidence_review set reviewed_at = null where evidence_id = (select min(evidence_id) from evidence) | REQUIREMENTS_CONFIRMED,CONTROLS_PASSED,CORRECTIONS_CLOSED",
			"update evidence set device_ref = 'PC-999' where evidence_id = (select max(evidence_id) from evidence) | REQUIREMENTS_CONFIRMED,CONTROLS_PASSED,CORRECTIONS_CLOSED" })
	void refusesIncompleteEvidence(String change, String remaining) throws Exception {
		corrected();
		withoutTriggers(() -> owner.update(change));
		assertThat(passed(detail())).containsExactly(remaining.trim().split(","));
		assertRefused(actions.latestRun());
	}

	@Test
	void requiresTheCurrentRevision() throws Exception {
		compliant();
		long run = actions.latestRun();
		assertUnchanged(() -> {
			for (String old : new String[] { null, "\"0\"", "\"99\"", "1", "*" }) {
				browser.ifMatch = old;
				HttpResponse<String> answer = send("{\"runId\":" + run + ",\"confirmed\":true}");
				assertError(answer, 409, "STALE", "M09");
				assertThat("\"" + json(answer).get("revision").asLong() + "\"").isEqualTo(actions.etag());
			}
		});
	}

	/** AC-16. The same click again is stale, and a later attempt finds the review approved. */
	@Test
	void approvesOnlyOnce() throws Exception {
		corrected();
		long run = actions.latestRun();
		assertThat(actions.approve().statusCode()).isEqualTo(201);
		browser.ifMatch = "\"" + (revision(detail()) - 1) + "\"";
		assertUnchanged(() -> {
			HttpResponse<String> repeated = send("{\"runId\":" + run + ",\"confirmed\":true}");
			assertError(repeated, 409, "STALE", "M09");
			assertThat(json(repeated).get("revision").asLong()).isEqualTo(revision(detail()));
			assertError(actions.approve(), 409, "STATE", "M08");
		});
	}

	@Test
	void savesOneOfSeveralSimultaneousApprovals() throws Exception {
		corrected();
		String body = "{\"runId\":" + actions.latestRun() + ",\"confirmed\":true}";
		long revision = revision(detail());
		List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Browser other = signedIn("test_officer");
			other.ifMatch = actions.etag();
			calls.add(() -> other.send("POST", path(), body));
		}
		List<HttpResponse<String>> answers = whileLocked(
				"select 1 from review where review_id = " + seed.review() + " for update", calls);
		assertThat(answers).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409, 409, 409);
		assertThat(answers).filteredOn(answer -> answer.statusCode() == 409)
			.allSatisfy(answer -> assertError(answer, 409, "STALE", "M09"));
		assertThat(approvalEvents()).hasSize(1);
		assertThat(owner.queryForObject("select count(*) from approval", Integer.class)).isEqualTo(1);
		assertThat(revision(detail())).isEqualTo(revision + 1);
	}

	// Access

	@Test
	void requiresSessionTokenAndOwnership() throws Exception {
		compliant();
		String body = "{\"runId\":" + actions.latestRun() + ",\"confirmed\":true}";
		browser.ifMatch = actions.etag();
		assertUnchanged(() -> {
			Browser stranger = anonymous();
			stranger.open();
			stranger.ifMatch = browser.ifMatch;
			assertError(stranger.send("POST", path(), body), 401, "AUTH", "M01");
			String token = browser.csrfToken;
			browser.csrfToken = null;
			assertError(send(body), 403, "DENIED", "M02");
			browser.csrfToken = token;
			assertError(browser.send("POST", "/api/v1/reviews/999999/approval", body), 404, "MISSING", "M03");
			assertError(browser.send("POST", "/api/v1/reviews/abc/approval", body), 404, "MISSING", "M03");
		});
		transferToAnotherOfficer(seed);
		assertUnchanged(() -> assertError(send(body), 404, "MISSING", "M03"));
	}

	@Test
	void refusesADeactivatedOfficer() throws Exception {
		compliant();
		owner.update("update officer set active = false");
		assertUnchanged(() -> assertError(actions.approve(), 401, "AUTH", "M01"));
	}

	// Rollback and permanence

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "approval|run_id < 0", "review|status <> 'APPROVED'",
			"audit_event|action <> 'APPROVED'" })
	void savesNothingIfOnePartFails(String table, String condition) throws Exception {
		corrected();
		owner.execute("alter table " + table + " add constraint test_failure check (" + condition + ") not valid");
		try {
			assertUnchanged(() -> {
				HttpResponse<String> answer = actions.approve();
				assertError(answer, 500, "SAVE", "M11");
				assertThat(answer.body()).doesNotContain("test_failure", "constraint");
			});
		}
		finally {
			owner.execute("alter table " + table + " drop constraint test_failure");
		}
		assertThat(actions.approve().statusCode()).isEqualTo(201);
	}

	/** Every other command finds the review closed. */
	@Test
	void makesTheReviewReadOnly() throws Exception {
		corrected();
		assertThat(actions.approve().statusCode()).isEqualTo(201);
		long correction = owner.queryForObject("select correction_id from correction", Long.class);
		long response = owner.queryForObject("select response_id from response", Long.class);
		long report = owner.queryForObject("select min(evidence_id) from evidence", Long.class);
		String review = "/api/v1/reviews/" + seed.review();
		browser.ifMatch = actions.etag();
		assertUnchanged(() -> {
			for (String[] command : new String[][] { { "PUT", review + "/policy" }, { "POST", review + "/runs" },
					{ "POST", review + "/corrections" }, { "POST", "/api/v1/corrections/" + correction + "/simulate" },
					{ "PUT", "/api/v1/evidence/" + report + "/review" },
					{ "POST", "/api/v1/responses/" + response + "/return" },
					{ "POST", "/api/v1/responses/" + response + "/accept" } }) {
				assertError(browser.send(command[0], command[1], "{\"scenario\":\"ALL_FIXED\",\"action\":\"OPEN\"}"), 409,
						"STATE", "M08");
			}
		});
	}

	// Helpers

	private interface Call {

		void run() throws Exception;

	}

	private void assertUnchanged(Call call) throws Exception {
		Map<String, Object> before = contents();
		call.run();
		assertThat(contents()).isEqualTo(before);
	}

	private void assertRefused(long run) throws Exception {
		assertUnchanged(() -> assertError(actions.approve(run), 409, "STATE", "M08"));
	}

	/** Creates a state that the database would normally refuse. Only the owner of the tables can. */
	private void withoutTriggers(Runnable change) {
		List<String> tables = List.of("finding", "response", "correction", "evidence", "evidence_review");
		tables.forEach(table -> owner.execute("alter table " + table + " disable trigger user"));
		try {
			change.run();
		}
		finally {
			tables.forEach(table -> owner.execute("alter table " + table + " enable trigger user"));
		}
	}

	private void status(String status) {
		owner.update("update review set status = ? where review_id = ?", status, seed.review());
	}

	private String path() {
		return "/api/v1/reviews/" + seed.review() + "/approval";
	}

	private HttpResponse<String> send(String body) throws Exception {
		return browser.send("POST", path(), body);
	}

	private JsonNode detail() throws Exception {
		return json(browser.send("GET", "/api/v1/reviews/" + seed.review(), null));
	}

	private static long revision(JsonNode detail) {
		return detail.get("revision").asLong();
	}

	private static List<String> passed(JsonNode detail) {
		List<String> passed = new ArrayList<>();
		assertThat(detail.get("approvalChecks").findValuesAsString("code")).isEqualTo(ALL_CHECKS);
		detail.get("approvalChecks").forEach(check -> {
			if (check.get("passed").asBoolean()) {
				passed.add(check.get("code").asString());
			}
		});
		return passed;
	}

	private List<String> approvalEvents() {
		return owner.queryForList("""
				select actor_type || ' ' || officer_id || ' ' || outcome || ' ' || detail from audit_event
				where action = 'APPROVED'""", String.class);
	}

}
