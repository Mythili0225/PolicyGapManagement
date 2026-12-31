package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.policygapmanagement.Browser;
import com.policygapmanagement.sampledata.SampleDataRegistration;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;

/** Assesses devices (A07) over HTTP in a temporary database. */
class AssessmentIT extends ReviewApiTestSupport {

	// Completed assessment

	/** AC-05, with the sample data and the observations of the Detailed Design. */
	@Test
	void findsThreeGapsForClientB() throws Exception {
		new SampleDataRegistration(owner.getDataSource()).register(PASSWORD);
		long id = owner.queryForObject("select review_id from review where status = 'REVIEW_REQUIREMENTS'", Long.class);
		owner.update("""
				update review set status = 'READY_TO_ASSESS', confirmed_at = now(), revision = 1
				where review_id = ?""", id);
		Browser browser = signedIn("officer_demo");
		browser.ifMatch = "\"1\"";
		Instant before = Instant.now().minusMillis(1);
		HttpResponse<String> response = browser.send("POST", path(id),
				new ClassPathResource("sample-data/client-b-observations.json")
					.getContentAsString(StandardCharsets.UTF_8));

		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		JsonNode answer = json(response);
		assertThat(answer.propertyNames()).containsExactly("reviewId", "status", "revision", "runId", "runNo",
				"assessedAt", "passedCount", "requiredCount", "findings", "settings");
		assertThat(answer.get("status").asString()).isEqualTo("GAPS_FOUND");
		assertThat(answer.get("revision").asLong()).isEqualTo(2);
		assertThat(answer.get("runNo").asInt()).isEqualTo(1);
		assertThat(answer.get("passedCount").asInt()).isEqualTo(2);
		assertThat(answer.get("requiredCount").asInt()).isEqualTo(5);
		assertThat(Instant.parse(answer.get("assessedAt").asString())).isBetween(before, Instant.now());
		assertThat(outcomes(answer)).containsExactly("USB ALLOWED GAP", "MAIL ALLOWED GAP", "LOCK 15 GAP",
				"DISK ENABLED PASS", "FIREWALL ENABLED PASS");
		assertThat(answer.at("/findings/2/reason").asString()).isEqualTo("Observed 15, required at most 5.");
		assertThat(answer.at("/settings/0").toString()).isEqualTo("""
				{"controlCode":"USB","observedValue":"ALLOWED","source":"IT sample",\
				"observedAt":"2026-12-27T00:00:00Z","verified":true}""");
		assertThat(response.body()).doesNotContain("officer", "assword");

		assertThat(owner.queryForMap("""
				select e.review_id = r.review_id as same_review, e.officer_id = r.officer_id as same_officer,
				    e.occurred_at = a.assessed_at as same_time, actor_type, action, outcome, detail, response_id
				from audit_event e join review r using (review_id) join assessment a using (review_id)
				where review_id = ?""", id))
			.containsEntry("same_review", true)
			.containsEntry("same_officer", true)
			.containsEntry("same_time", true)
			.containsEntry("actor_type", "OFFICER")
			.containsEntry("action", "RUN_SAVED")
			.containsEntry("outcome", "SUCCESS")
			.containsEntry("detail", "Run 1. 2 of 5 passed. Gaps: USB, MAIL, LOCK.")
			.containsEntry("response_id", null);

		// A05 and the dashboard show the same result.
		JsonNode detail = json(browser.send("GET", "/api/v1/reviews/" + id, null));
		for (String field : List.of("status", "revision", "settings")) {
			assertThat(detail.get(field)).as(field).isEqualTo(answer.get(field));
		}
		for (String field : List.of("runId", "runNo", "assessedAt", "passedCount", "requiredCount", "findings")) {
			assertThat(detail.get("latestRun").get(field)).as(field).isEqualTo(answer.get(field));
		}
		JsonNode list = json(browser.send("GET", "/api/v1/reviews", null));
		assertThat(list.at("/counts/openGaps").asInt()).isEqualTo(3);
		assertThat(list.at("/counts/approvedDevices").asInt()).isEqualTo(1);
	}

	@Test
	void leadsToApprovalWithoutApprovingIfEverythingPasses() throws Exception {
		Seed seed = confirmed();
		HttpResponse<String> response = assess(seed, 1, report());
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		assertThat(json(response).get("status").asString()).isEqualTo("READY_FOR_APPROVAL");
		assertThat(json(response).get("passedCount").asInt()).isEqualTo(5);
		assertThat(outcomes(json(response))).allMatch(outcome -> outcome.endsWith(" PASS"));
		assertThat(count("approval")).isZero();
		assertThat(count("correction")).isZero();
		assertThat(owner.queryForObject("select detail from audit_event", String.class))
			.isEqualTo("Run 1. 5 of 5 passed.");
	}

	/** The same report gives another result under other rules, so nothing depends on the client. */
	@Test
	void followsTheConfirmedRules() throws Exception {
		Seed seed = review("Client B", "PC-1");
		owner.update("update rule set target_value = 'ALLOWED' where policy_id = ? and control_code in ('USB', 'MAIL')",
				seed.policy());
		owner.update("update rule set target_value = '15' where policy_id = ? and control_code = 'LOCK'",
				seed.policy());
		SchemaFixture.confirm(owner, seed);
		ObjectNode report = report();
		values(report).put("USB", "ALLOWED").put("MAIL", "BLOCKED").put("LOCK", 15);
		assertThat(outcomes(json(assess(seed, 1, report)))).containsExactly("USB ALLOWED PASS", "MAIL BLOCKED GAP",
				"LOCK 15 PASS", "DISK ENABLED PASS", "FIREWALL ENABLED PASS");
	}

	/** AC-06, for a limit of five minutes. */
	@ParameterizedTest
	@CsvSource({ "1,PASS", "4,PASS", "5,PASS", "6,GAP", "61,GAP", "99999999999999999999,GAP" })
	void comparesTheScreenLock(String minutes, String outcome) throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report();
		values(report).put("LOCK", minutes);
		HttpResponse<String> response = assess(seed, 1, report);
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		assertThat(outcomes(json(response))).contains("LOCK " + minutes + " " + outcome);
	}

	@Test
	void ignoresResultsSentByTheBrowser() throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report();
		values(report).put("USB", "ALLOWED");
		report.put("passedCount", 5).put("status", "APPROVED").putArray("findings").addObject().put("outcome", "PASS");
		JsonNode answer = json(assess(seed, 1, report));
		assertThat(answer.get("status").asString()).isEqualTo("GAPS_FOUND");
		assertThat(answer.get("passedCount").asInt()).isEqualTo(4);
	}

	// Draft

	/** AC-04 */
	@Test
	void keepsAnIncompleteReportAsADraftUntilItIsCompleted() throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report();
		values(report).remove("FIREWALL");
		HttpResponse<String> response = assess(seed, 1, report);
		assertDraft(response, 2, "FIREWALL");
		JsonNode answer = json(response);
		assertThat(answer.propertyNames()).containsExactly("code", "messageKey", "reviewId", "status", "revision",
				"fields", "settings");
		assertThat(verified(answer)).containsExactly(true, true, true, true, false);
		assertThat(owner.queryForMap("select actor_type, action, outcome, detail from audit_event"))
			.containsEntry("actor_type", "OFFICER")
			.containsEntry("action", "DRAFT_SAVED")
			.containsEntry("outcome", "INCOMPLETE")
			.containsEntry("detail", "Unverified: FIREWALL.");
		assertThat(json(signedIn("test_officer").send("GET", "/api/v1/reviews/" + seed.review(), null))
			.get("settings")).isEqualTo(answer.get("settings"));

		// The same draft again is one more command, although no value changes.
		assertDraft(assess(seed, 2, report), 3, "FIREWALL");
		assertThat(count("setting")).isEqualTo(5);

		values(report).put("FIREWALL", "ENABLED");
		report.put("source", "Second report");
		HttpResponse<String> completed = assess(seed, 3, report);
		assertThat(completed.statusCode()).as(completed.body()).isEqualTo(201);
		assertThat(json(completed).get("revision").asLong()).isEqualTo(4);
		assertThat(json(completed).get("status").asString()).isEqualTo("READY_FOR_APPROVAL");
		assertThat(owner.queryForList("select distinct source from setting", String.class))
			.containsExactly("Second report");
		assertThat(count("setting")).isEqualTo(5);
		assertThat(owner.queryForList("select action from audit_event order by event_id", String.class))
			.containsExactly("DRAFT_SAVED", "DRAFT_SAVED", "RUN_SAVED");
	}

	@ParameterizedTest
	@CsvSource(value = { "LOCK,0", "LOCK,-5", "LOCK,5.5", "LOCK,05", "LOCK,five", "LOCK,''", "LOCK,'  '", "LOCK,NULL",
			"USB,MAYBE", "MAIL,blocked", "DISK,ALLOWED", "FIREWALL,NULL" }, nullValues = "NULL")
	void leavesMissingAndInvalidValuesUnverified(String control, String value) throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report();
		values(report).put(control, value);
		assertDraft(assess(seed, 1, report), 2, control);
		// The value stays as IT reported it. Nothing is filled in.
		assertThat(owner.queryForObject("select observed_value from setting where rule_id = ?", String.class,
				seed.rules().get(control))).isEqualTo(value == null || value.isBlank() ? null : value);
	}

	@Test
	void acceptsNumbersAsText() throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report();
		values(report).put("LOCK", 0);
		assertDraft(assess(seed, 1, report), 2, "LOCK");
		values(report).put("LOCK", " 5 ");
		assertThat(assess(seed, 2, report).statusCode()).isEqualTo(201);
	}

	/** Without its source and time, no value counts as verified. */
	@Test
	void needsTheSourceAndTime() throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report();
		report.put("source", "   ");
		assertDraft(assess(seed, 1, report), 2, "source");
		report.put("source", "IT").remove("observedAt");
		HttpResponse<String> response = assess(seed, 2, report);
		assertDraft(response, 3, "observedAt");
		assertThat(verified(json(response))).containsOnly(false);
		assertDraft(send(seed, 3, "{}"), 4, "source", "observedAt", "USB", "MAIL", "LOCK", "DISK", "FIREWALL");
	}

	// Rejected input. Nothing may be saved.

	@Test
	void rejectsAReportFromTheFuture() throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report().put("observedAt", Instant.now().plusSeconds(60).toString());
		assertRejected(seed, report.toString(), "observedAt");
		// Also in a draft.
		values(report).remove("USB");
		assertRejected(seed, report.toString(), "observedAt");
		// Now, written in another time zone.
		report.put("observedAt", Instant.now().atOffset(java.time.ZoneOffset.ofHours(9)).toString());
		assertThat(assess(seed, 1, report).statusCode()).isEqualTo(200);
	}

	@ParameterizedTest
	@ValueSource(strings = { "yesterday", "2026-12-27", "2026-12-27T09:00:00", "2026-13-27T09:00:00Z",
			"-0044-03-15T12:00:00Z" })
	void rejectsUnusableTimes(String time) throws Exception {
		assertRejected(confirmed(), report().put("observedAt", time).toString(), "observedAt");
	}

	@Test
	void rejectsTextThatCannotBeStored() throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report().put("source", "x".repeat(121));
		values(report).put("USB", "x".repeat(65)).put("MAIL", "BLO\u0000CKED");
		assertRejected(seed, report.toString(), "source", "USB", "MAIL");
		assertRejected(seed, report().put("source", "a\u0000b").toString(), "source");
		assertThat(assess(seed, 1, report().put("source", "  " + "あ".repeat(120) + " ")).statusCode()).isEqualTo(201);
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "{", "null", "[]", "{\"values\":5}", "{\"values\":[]}",
			"{\"values\":{\"CAMERA\":\"BLOCKED\"}}", "{\"values\":{\"usb\":\"BLOCKED\"}}",
			"{\"values\":{\"USB\":\"BLOCKED\",\"USB\":\"BLOCKED\"}}", "{\"values\":{\"USB\":null,\"USB\":\"BLOCKED\"}}",
			"{\"values\":{\"USB\":true}}", "{\"values\":{\"USB\":[\"BLOCKED\"]}}", "{\"source\":{}}" })
	void rejectsUnreadableBodies(String body) throws Exception {
		assertRejected(confirmed(), body);
	}

	// Access

	@Test
	void refusesRequestsWithoutSessionTokenOrOwnership() throws Exception {
		Seed seed = confirmed();
		Map<String, Object> before = contents();
		String report = report().toString();
		Browser stranger = anonymous();
		stranger.open();
		stranger.ifMatch = "\"1\"";
		assertError(stranger.send("POST", path(seed.review()), report), 401, "AUTH", "M01");

		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"1\"";
		String token = browser.csrfToken;
		for (String wrong : new String[] { null, "wrong" }) {
			browser.csrfToken = wrong;
			assertError(browser.send("POST", path(seed.review()), report), 403, "DENIED", "M02");
		}
		browser.csrfToken = token;
		assertError(browser.send("POST", path(seed.review() + 1000), report), 404, "MISSING", "M03");
		assertError(browser.send("POST", path("abc"), report), 404, "MISSING", "M03");
		assertThat(contents()).isEqualTo(before);

		transferToAnotherOfficer(seed);
		Map<String, Object> transferred = contents();
		for (String revision : List.of("\"1\"", "\"7\"")) {
			browser.ifMatch = revision;
			assertError(browser.send("POST", path(seed.review()), report), 404, "MISSING", "M03");
			assertError(browser.send("POST", path(seed.review()), "{}"), 404, "MISSING", "M03");
		}
		assertThat(contents()).isEqualTo(transferred);

		owner.update("update officer set active = false");
		assertError(browser.send("POST", path(seed.review()), report), 401, "AUTH", "M01");
	}

	// Revision and status

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "\"0\"", "1", "\"2\"", "*" })
	void requiresTheCurrentRevision(String ifMatch) throws Exception {
		Seed seed = confirmed();
		Map<String, Object> before = contents();
		Browser browser = signedIn("test_officer");
		browser.ifMatch = ifMatch;
		HttpResponse<String> response = browser.send("POST", path(seed.review()), report().toString());
		assertError(response, 409, "STALE", "M09");
		assertThat(json(response).get("revision").asLong()).isEqualTo(1);
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void requiresConfirmedRequirements() throws Exception {
		Seed seed = review("Client A", "PC-1");
		Map<String, Object> before = contents();
		assertError(assess(seed, 0, report()), 409, "STATE", "M08");
		assertError(send(seed, 0, "{}"), 409, "STATE", "M08");
		assertThat(contents()).isEqualTo(before);
	}

	@ParameterizedTest
	@ValueSource(strings = { "GAPS_FOUND", "IN_PROGRESS", "REVIEW_EVIDENCE", "READY_FOR_APPROVAL", "APPROVED",
			"READY_TO_ASSESS" })
	void neverChangesAnAssessedReview(String status) throws Exception {
		Seed seed = review("Client A", "PC-1");
		firstRun(seed, SchemaFixture.USB_GAP);
		owner.update("update review set status = ?", status);
		Map<String, Object> before = contents();
		assertError(assess(seed, 1, report()), 409, "STATE", "M08");
		assertThat(contents()).isEqualTo(before);
	}

	@ParameterizedTest
	@ValueSource(strings = { "client_ref", "project_ref" })
	void rejectsAPolicyOfAnotherClientOrProject(String column) throws Exception {
		Seed seed = confirmed();
		owner.update("update assignment set " + column + " = 'Other'");
		Map<String, Object> before = contents();
		HttpResponse<String> response = assess(seed, 1, report());
		assertError(response, 422, "POLICY", "M04");
		assertThat(json(response).get("fields").toString()).isEqualTo("[\"version\"]");
		assertThat(contents()).isEqualTo(before);
	}

	// Concurrency

	@ParameterizedTest
	@CsvSource({ "true,201,RUN_SAVED", "false,200,DRAFT_SAVED" })
	void acceptsOneOfSeveralSimultaneousSubmissions(boolean complete, int status, String action) throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report();
		if (!complete) {
			values(report).remove("USB");
		}
		List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Browser browser = signedIn("test_officer");
			browser.ifMatch = "\"1\"";
			calls.add(() -> browser.send("POST", path(seed.review()), report.toString()));
		}
		List<HttpResponse<String>> responses = whileLocked(
				"select 1 from review where review_id = " + seed.review() + " for update", calls);
		assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(status, 409, 409, 409);
		assertThat(responses).filteredOn(response -> response.statusCode() == 409)
			.allSatisfy(response -> assertError(response, 409, "STALE", "M09"));
		assertThat(owner.queryForObject("select revision from review", Long.class)).isEqualTo(2);
		assertThat(owner.queryForList("select action from audit_event", String.class)).containsExactly(action);
		assertThat(count("setting")).isEqualTo(5);
		assertThat(count("assessment")).isEqualTo(complete ? 1 : 0);
		assertThat(count("finding")).isEqualTo(complete ? 5 : 0);
	}

	// Rollback

	@ParameterizedTest
	@CsvSource({ "finding,effective_value <> 'BLOCKED'", "audit_event,action <> 'RUN_SAVED'",
			"review,status <> 'READY_FOR_APPROVAL'" })
	void savesNothingIfOnePartFails(String table, String condition) throws Exception {
		Seed seed = confirmed();
		Map<String, Object> before = contents();
		owner.execute("alter table " + table + " add constraint test_failure check (" + condition + ")");
		try {
			HttpResponse<String> response = assess(seed, 1, report());
			assertError(response, 500, "SAVE", "M11");
			assertThat(response.body()).doesNotContain("test_failure", table, "constraint");
			assertThat(contents()).isEqualTo(before);
		}
		finally {
			owner.execute("alter table " + table + " drop constraint test_failure");
		}
		assertThat(assess(seed, 1, report()).statusCode()).isEqualTo(201);
	}

	/** The draft must survive a failed attempt to complete it. */
	@Test
	void keepsTheDraftIfCompletingItFails() throws Exception {
		Seed seed = confirmed();
		ObjectNode report = report();
		values(report).remove("USB");
		assertDraft(assess(seed, 1, report), 2, "USB");
		Map<String, Object> draft = contents();
		owner.execute("alter table audit_event add constraint test_failure check (action <> 'RUN_SAVED')");
		try {
			assertError(assess(seed, 2, report()), 500, "SAVE", "M11");
			assertThat(contents()).isEqualTo(draft);
		}
		finally {
			owner.execute("alter table audit_event drop constraint test_failure");
		}
	}

	// Helpers

	private static String path(Object id) {
		return "/api/v1/reviews/" + id + "/runs";
	}

	/** A review ready for assessment, at revision 1. */
	private Seed confirmed() {
		Seed seed = review("Client A", "PC-1");
		SchemaFixture.confirm(owner, seed);
		return seed;
	}

	/** Meets every seeded rule. */
	private static ObjectNode report() {
		ObjectNode report = JsonMapper.shared().createObjectNode();
		report.put("source", "IT inventory").put("observedAt", "2026-12-27T09:00:00+09:00");
		ObjectNode values = report.putObject("values");
		SchemaFixture.COMPLIANT.forEach(values::put);
		return report;
	}

	private static ObjectNode values(ObjectNode report) {
		return (ObjectNode) report.get("values");
	}

	private HttpResponse<String> assess(Seed seed, long revision, ObjectNode report) throws Exception {
		return send(seed, revision, report.toString());
	}

	private HttpResponse<String> send(Seed seed, long revision, String body) throws Exception {
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"" + revision + "\"";
		return browser.send("POST", path(seed.review()), body);
	}

	private void assertDraft(HttpResponse<String> response, long revision, String... fields) {
		assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
		JsonNode answer = json(response);
		assertThat(answer.get("code").asString()).isEqualTo("INCOMPLETE");
		assertThat(answer.get("messageKey").asString()).isEqualTo("M05");
		assertThat(answer.get("status").asString()).isEqualTo("EVIDENCE_NEEDED");
		assertThat(answer.get("revision").asLong()).isEqualTo(revision);
		assertThat(owner.queryForObject("select status || revision from review", String.class))
			.isEqualTo("EVIDENCE_NEEDED" + revision);
		assertThat(fields(answer)).containsExactly(fields);
		assertThat(count("assessment")).isZero();
		assertThat(count("finding")).isZero();
	}

	private void assertRejected(Seed seed, String body, String... fields) throws Exception {
		Map<String, Object> before = contents();
		HttpResponse<String> response = send(seed, 1, body);
		assertError(response, 422, "REQUEST", "M06");
		assertThat(fields(json(response))).containsExactly(fields);
		assertThat(contents()).isEqualTo(before);
	}

	private static List<String> fields(JsonNode answer) {
		List<String> fields = new ArrayList<>();
		answer.path("fields").forEach((Consumer<JsonNode>) field -> fields.add(field.asString()));
		return fields;
	}

	private static List<String> outcomes(JsonNode answer) {
		List<String> outcomes = new ArrayList<>();
		answer.get("findings")
			.forEach((Consumer<JsonNode>) finding -> outcomes.add(finding.get("controlCode").asString() + " "
					+ finding.get("effectiveValue").asString() + " " + finding.get("outcome").asString()));
		return outcomes;
	}

	private static List<Boolean> verified(JsonNode answer) {
		List<Boolean> verified = new ArrayList<>();
		answer.get("settings").forEach((Consumer<JsonNode>) setting -> verified.add(setting.get("verified").asBoolean()));
		return verified;
	}

	private int count(String table) {
		return owner.queryForObject("select count(*) from " + table, Integer.class);
	}

}
