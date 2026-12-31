package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.policygapmanagement.Browser;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;

/** Requests corrections (A08) over HTTP in a temporary database. */
class CorrectionIT extends ReviewApiTestSupport {

	/** Client B of the Detailed Design: two of five pass. */
	static final Map<String, String> CLIENT_B = SchemaFixture.values("ALLOWED", "ALLOWED", "15", "ENABLED", "ENABLED");

	private long run;

	// Request

	/** AC-07 */
	@Test
	void requestsAllGapsAtOnce() throws Exception {
		Seed seed = assessed(CLIENT_B);
		ObjectNode order = order();
		order.remove("dueDate");
		assertRejected(seed, order, "dueDate");

		HttpResponse<String> response = send(seed, 1, order().put("instructions", "  Fix these.\r\nThen test. "));
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		JsonNode answer = json(response);
		assertThat(answer.propertyNames()).containsExactly("reviewId", "status", "revision", "correctionId", "request");
		assertThat(answer.get("status").asString()).isEqualTo("IN_PROGRESS");
		assertThat(answer.get("revision").asLong()).isEqualTo(2);
		JsonNode request = answer.get("request");
		assertThat(request.get("correctionId")).isEqualTo(answer.get("correctionId"));
		assertThat(request.get("runId").asLong()).isEqualTo(run);
		assertThat(request.get("status").asString()).isEqualTo("OPEN");
		assertThat(request.get("ownerTeam").asString()).isEqualTo("IT");
		assertThat(request.get("dueDate").asString()).isEqualTo(today().toString());
		assertThat(request.get("instructions").asString()).isEqualTo("Fix these.\nThen test.");
		assertThat(request.get("items").findValuesAsString("controlCode")).containsExactly("USB", "MAIL", "LOCK");
		assertThat(request.get("items").findValuesAsString("requestedValue")).containsExactly("BLOCKED", "BLOCKED",
				"5");
		assertThat(request.get("response").isNull()).isTrue();
		assertThat(request.get("history").isEmpty()).isTrue();
		assertThat(request.get("scenarios").toString()).isEqualTo("[\"ALL_FIXED\",\"LOCK_6\",\"WRONG_DEVICE\"]");
		assertThat(response.body()).doesNotContain("officer", "assword");

		// Every gap of the run has an item, and nothing else changed.
		assertThat(owner.queryForObject("""
				select count(*) from finding f left join correction_item i using (finding_id)
				where (f.outcome = 'GAP') <> (i.item_id is not null)""", Long.class)).isZero();
		assertThat(owner.queryForMap("""
				select e.officer_id = r.officer_id as same_officer, actor_type, action, outcome, detail
				from audit_event e join review r using (review_id)"""))
			.containsEntry("same_officer", true)
			.containsEntry("actor_type", "OFFICER")
			.containsEntry("action", "CORRECTION_CREATED")
			.containsEntry("outcome", "SUCCESS")
			.containsEntry("detail", "Request " + answer.get("correctionId") + " for run 1, due " + today()
					+ ". Gaps: USB, MAIL, LOCK.");
		assertThat(count("assessment")).isEqualTo(1);
		assertThat(count("response")).isZero();

		// A05 and the dashboard show the same result.
		Browser browser = signedIn("test_officer");
		JsonNode detail = json(browser.send("GET", "/api/v1/reviews/" + seed.review(), null));
		assertThat(detail.get("request")).isEqualTo(request);
		assertThat(detail.get("revision")).isEqualTo(answer.get("revision"));
		JsonNode list = json(browser.send("GET", "/api/v1/reviews", null));
		assertThat(list.at("/items/0/status").asString()).isEqualTo("IN_PROGRESS");
		assertThat(list.at("/counts/openGaps").asInt()).isEqualTo(3);
	}

	/** The targets come from the agreement, so nothing depends on the client. */
	@Test
	void requestsTheValuesOfTheAgreement() throws Exception {
		Seed seed = review("Client C", "PC-1");
		owner.update("update rule set target_value = '10' where control_code = 'LOCK'");
		run = firstRun(seed, SchemaFixture.values("BLOCKED", "BLOCKED", "15", "ENABLED", "DISABLED"));
		JsonNode request = json(send(seed, 1, order())).get("request");
		assertThat(request.get("items").findValuesAsString("controlCode")).containsExactly("LOCK", "FIREWALL");
		assertThat(request.get("items").findValuesAsString("requestedValue")).containsExactly("10", "ENABLED");
	}

	@Test
	void ignoresGapsSentByTheBrowser() throws Exception {
		Seed seed = assessed(CLIENT_B);
		ObjectNode order = order().put("status", "APPROVED");
		order.putArray("items").addObject().put("controlCode", "USB").put("requestedValue", "ALLOWED");
		assertThat(json(send(seed, 1, order)).at("/request/items").findValuesAsString("requestedValue"))
			.containsExactly("BLOCKED", "BLOCKED", "5");
	}

	// Rejected input. Nothing may be saved.

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "   ", "\n\t", "a\u0000b", "a\u001bb" })
	void needsUsableInstructions(String text) throws Exception {
		assertRejected(assessed(CLIENT_B), order().put("instructions", text), "instructions");
	}

	@Test
	void limitsTheInstructionsToAThousandCharacters() throws Exception {
		Seed seed = assessed(CLIENT_B);
		assertRejected(seed, order().put("instructions", "あ".repeat(1001)), "instructions");
		// An emoji is one character, although Java counts two.
		assertThat(send(seed, 1, order().put("instructions", " " + "😀".repeat(1000) + " ")).statusCode())
			.isEqualTo(201);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "tomorrow", "2027-02-30", "2027-1-5", "2027/01/05", "2027-01-05T00:00:00Z",
			"+12027-01-05", "2020-01-01" })
	void needsAUsableDueDate(String date) throws Exception {
		assertRejected(assessed(CLIENT_B), order().put("dueDate", date), "dueDate");
	}

	@Test
	void acceptsTodayInJapanButNotYesterday() throws Exception {
		Seed seed = assessed(CLIENT_B);
		assertRejected(seed, order().put("dueDate", today().minusDays(1).toString()), "dueDate");
		assertThat(send(seed, 1, order().put("dueDate", today().toString())).statusCode()).isEqualTo(201);
	}

	@Test
	void needsTheItTeamAndTheLatestRun() throws Exception {
		Seed seed = assessed(CLIENT_B);
		assertRejected(seed, order().put("ownerTeam", "Sales"), "ownerTeam");
		assertRejected(seed, order().put("runId", run + 1), "runId");
		assertRejected(seed, JsonMapper.shared().createObjectNode(), "runId", "ownerTeam", "dueDate", "instructions");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "{", "null", "[]", "{\"runId\":\"x\"}", "{\"instructions\":{}}" })
	void rejectsUnreadableBodies(String body) throws Exception {
		Seed seed = assessed(CLIENT_B);
		Map<String, Object> before = contents();
		assertError(send(seed, 1, body), 422, "REQUEST", "M06");
		assertThat(contents()).isEqualTo(before);
	}

	// Access

	@Test
	void refusesRequestsWithoutSessionTokenOrOwnership() throws Exception {
		Seed seed = assessed(CLIENT_B);
		Map<String, Object> before = contents();
		String order = order().toString();
		Browser stranger = anonymous();
		stranger.open();
		stranger.ifMatch = "\"1\"";
		assertError(stranger.send("POST", path(seed.review()), order), 401, "AUTH", "M01");

		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"1\"";
		String token = browser.csrfToken;
		for (String wrong : new String[] { null, "wrong" }) {
			browser.csrfToken = wrong;
			assertError(browser.send("POST", path(seed.review()), order), 403, "DENIED", "M02");
		}
		browser.csrfToken = token;
		assertError(browser.send("POST", path(seed.review() + 1000), order), 404, "MISSING", "M03");
		assertError(browser.send("POST", path("abc"), order), 404, "MISSING", "M03");
		assertThat(contents()).isEqualTo(before);

		transferToAnotherOfficer(seed);
		Map<String, Object> transferred = contents();
		assertError(browser.send("POST", path(seed.review()), order), 404, "MISSING", "M03");
		assertThat(contents()).isEqualTo(transferred);

		owner.update("update officer set active = false");
		assertError(browser.send("POST", path(seed.review()), order), 401, "AUTH", "M01");
	}

	// Revision and status

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "\"0\"", "1", "\"2\"", "*" })
	void requiresTheCurrentRevision(String ifMatch) throws Exception {
		Seed seed = assessed(CLIENT_B);
		Map<String, Object> before = contents();
		Browser browser = signedIn("test_officer");
		browser.ifMatch = ifMatch;
		HttpResponse<String> response = browser.send("POST", path(seed.review()), order().toString());
		assertError(response, 409, "STALE", "M09");
		assertThat(json(response).get("revision").asLong()).isEqualTo(1);
		assertThat(contents()).isEqualTo(before);
	}

	@ParameterizedTest
	@ValueSource(strings = { "READY_TO_ASSESS", "EVIDENCE_NEEDED", "IN_PROGRESS", "REVIEW_EVIDENCE",
			"READY_FOR_APPROVAL", "APPROVED" })
	void requiresAReviewWithGaps(String status) throws Exception {
		Seed seed = assessed(CLIENT_B);
		owner.update("update review set status = ?", status);
		assertWrongState(seed);
	}

	@Test
	void refusesAnApprovedReview() throws Exception {
		Seed seed = review("Client A", "PC-1");
		approve(seed);
		run = owner.queryForObject("select run_id from assessment", Long.class);
		assertWrongState(seed);
	}

	/** Statuses that contradict the findings. They cannot arise through the application. */
	@Test
	void neverRequestsWithoutGapsOrTwiceForOneRun() throws Exception {
		Seed seed = assessed(SchemaFixture.COMPLIANT);
		assertWrongState(seed);
		owner.update("update finding set outcome = 'GAP', effective_value = 'ALLOWED' where setting_id = "
				+ "(select setting_id from setting join rule using (rule_id) where control_code = 'USB')");
		assertThat(send(seed, 1, order()).statusCode()).isEqualTo(201);
		owner.update("update review set status = 'GAPS_FOUND', revision = 1");
		assertWrongState(seed);
	}

	@Test
	void refusesASecondRequest() throws Exception {
		Seed seed = assessed(CLIENT_B);
		assertThat(send(seed, 1, order()).statusCode()).isEqualTo(201);
		Map<String, Object> saved = contents();
		assertError(send(seed, 1, order()), 409, "STALE", "M09");
		assertError(send(seed, 2, order()), 409, "STATE", "M08");
		assertThat(contents()).isEqualTo(saved);
	}

	// Concurrency and rollback

	@Test
	void acceptsOneOfSeveralSimultaneousRequests() throws Exception {
		Seed seed = assessed(CLIENT_B);
		List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Browser browser = signedIn("test_officer");
			browser.ifMatch = "\"1\"";
			calls.add(() -> browser.send("POST", path(seed.review()), order().toString()));
		}
		List<HttpResponse<String>> responses = whileLocked(
				"select 1 from review where review_id = " + seed.review() + " for update", calls);
		assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409, 409, 409);
		assertThat(responses).filteredOn(response -> response.statusCode() == 409)
			.allSatisfy(response -> assertError(response, 409, "STALE", "M09"));
		assertThat(owner.queryForObject("select revision from review", Long.class)).isEqualTo(2);
		assertThat(count("correction")).isEqualTo(1);
		assertThat(count("correction_item")).isEqualTo(3);
		assertThat(count("audit_event")).isEqualTo(1);
	}

	@ParameterizedTest
	@CsvSource({ "correction_item,requested_value <> '5'", "audit_event,action <> 'CORRECTION_CREATED'",
			"review,status <> 'IN_PROGRESS'" })
	void savesNothingIfOnePartFails(String table, String condition) throws Exception {
		Seed seed = assessed(CLIENT_B);
		Map<String, Object> before = contents();
		owner.execute("alter table " + table + " add constraint test_failure check (" + condition + ")");
		try {
			HttpResponse<String> response = send(seed, 1, order());
			assertError(response, 500, "SAVE", "M11");
			assertThat(response.body()).doesNotContain("test_failure", table, "constraint");
			assertThat(contents()).isEqualTo(before);
		}
		finally {
			owner.execute("alter table " + table + " drop constraint test_failure");
		}
		assertThat(send(seed, 1, order()).statusCode()).isEqualTo(201);
	}

	// Helpers

	private Seed assessed(Map<String, String> values) {
		Seed seed = review("Client B", "PC-001");
		run = firstRun(seed, values);
		return seed;
	}

	private static LocalDate today() {
		return LocalDate.now(ZoneId.of("Asia/Tokyo"));
	}

	private ObjectNode order() {
		return JsonMapper.shared()
			.createObjectNode()
			.put("runId", run)
			.put("ownerTeam", "IT")
			.put("dueDate", today().toString())
			.put("instructions", "Correct USB, email and screen lock.");
	}

	private static String path(Object id) {
		return "/api/v1/reviews/" + id + "/corrections";
	}

	private HttpResponse<String> send(Seed seed, long revision, Object body) throws Exception {
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"" + revision + "\"";
		return browser.send("POST", path(seed.review()), body.toString());
	}

	private void assertRejected(Seed seed, ObjectNode order, String... fields) throws Exception {
		Map<String, Object> before = contents();
		HttpResponse<String> response = send(seed, 1, order);
		assertError(response, 422, "REQUEST", "M06");
		assertThat(JsonMapper.shared().convertValue(json(response).get("fields"), String[].class))
			.containsExactly(fields);
		assertThat(contents()).isEqualTo(before);
	}

	private void assertWrongState(Seed seed) throws Exception {
		Map<String, Object> before = contents();
		long revision = owner.queryForObject("select revision from review", Long.class);
		assertError(send(seed, revision, order()), 409, "STATE", "M08");
		assertThat(contents()).isEqualTo(before);
	}

	private long count(String table) {
		return owner.queryForObject("select count(*) from " + table, Long.class);
	}

}
