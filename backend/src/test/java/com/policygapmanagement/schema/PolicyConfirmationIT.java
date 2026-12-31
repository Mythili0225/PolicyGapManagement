package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import com.policygapmanagement.Browser;
import com.policygapmanagement.sampledata.SampleDataRegistration;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;

/** Confirms security requirements (A06) over HTTP in a temporary database. */
class PolicyConfirmationIT extends ReviewApiTestSupport {

	// Confirmation

	@Test
	void confirmsUnchangedRequirements() throws Exception {
		Seed seed = review("Client A", "PC-1");
		List<Map<String, Object>> rules = rules(seed);
		Instant before = Instant.now().minusMillis(1);
		HttpResponse<String> response = confirm(seed, body(seed));
		Instant after = Instant.now();

		assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
		JsonNode answer = json(response);
		assertThat(answer.propertyNames()).containsExactly("reviewId", "status", "revision", "confirmedAt", "policy");
		assertThat(answer.get("reviewId").asLong()).isEqualTo(seed.review());
		assertThat(answer.get("status").asString()).isEqualTo("READY_TO_ASSESS");
		assertThat(answer.get("revision").asLong()).isEqualTo(1);
		assertThat(Instant.parse(answer.get("confirmedAt").asString())).isBetween(before, after);
		assertThat(answer.at("/policy/frozen").asBoolean()).isTrue();
		assertThat(answer.at("/policy/rules").size()).isEqualTo(5);

		assertThat(rules(seed)).isEqualTo(rules);
		assertThat(reviewRow(seed)).containsEntry("status", "READY_TO_ASSESS").containsEntry("revision", 1L);
		Map<String, Object> event = owner.queryForMap("""
				select e.review_id, e.officer_id, actor_type, action, outcome, detail, occurred_at = confirmed_at as same_time
				from audit_event e join review using (review_id)""");
		assertThat(event).containsEntry("review_id", seed.review())
			.containsEntry("officer_id", officer)
			.containsEntry("actor_type", "OFFICER")
			.containsEntry("action", "POLICY_CONFIRMED")
			.containsEntry("outcome", "SUCCESS")
			.containsEntry("detail", "Agreement " + seed.policy() + ".")
			.containsEntry("same_time", true);

		// A05 shows the same result.
		JsonNode detail = json(signedIn("test_officer").send("GET", "/api/v1/reviews/" + seed.review(), null));
		for (String field : List.of("status", "revision", "confirmedAt", "policy")) {
			assertThat(detail.get(field)).as(field).isEqualTo(answer.get(field));
		}
	}

	@Test
	void savesCorrectedRulesWithTheConfirmation() throws Exception {
		Seed seed = review("Client A", "PC-1");
		ObjectNode body = body(seed);
		rule(body, "USB").put("targetValue", "ALLOWED");
		rule(body, "LOCK").put("targetValue", "60");
		rule(body, "DISK").put("clause", "  Section 9 ");
		HttpResponse<String> response = confirm(seed, body);
		assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
		assertThat(json(response).at("/policy/rules/2/targetValue").asString()).isEqualTo("60");
		assertThat(owner.queryForList("""
				select control_code || ' ' || clause || ' ' || operator || ' ' || target_value from rule
				where policy_id = ? order by rule_id""", String.class, seed.policy())).containsExactly(
				"USB Section 4 EQ ALLOWED", "MAIL Section 4 EQ BLOCKED", "LOCK Section 4 LTE 60",
				"DISK Section 9 EQ ENABLED", "FIREWALL Section 4 EQ ENABLED");
		assertThat(reviewRow(seed)).containsEntry("revision", 1L);
		assertThat(owner.queryForObject("select detail from audit_event", String.class)).isEqualTo("Agreement "
				+ seed.policy() + ". USB changed from BLOCKED to ALLOWED. LOCK changed from 5 to 60. DISK clause changed.");
	}

	@Test
	void confirmsClientBOfTheSampleDataAndKeepsItsUnit() throws Exception {
		new SampleDataRegistration(owner.getDataSource()).register(PASSWORD);
		long id = owner.queryForObject("select review_id from review where status = 'REVIEW_REQUIREMENTS'", Long.class);
		Browser browser = signedIn("officer_demo");
		JsonNode detail = json(browser.send("GET", "/api/v1/reviews/" + id, null));
		ObjectNode body = JsonMapper.shared().createObjectNode();
		body.set("version", detail.at("/policy/version"));
		body.set("effectiveDate", detail.at("/policy/effectiveDate"));
		// The rules of A05 can be sent back as they are, including fields that A06 does not need.
		body.set("rules", detail.at("/policy/rules"));
		body.put("assignmentVerified", true).put("requirementsReviewed", true);
		browser.ifMatch = "\"0\"";
		HttpResponse<String> response = browser.send("PUT", path(id), body.toString());
		assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
		assertThat(response.body()).doesNotContain("officer", "assword");
		assertThat(json(response).at("/policy/rules/2").toString()).isEqualTo(
				"{\"controlCode\":\"LOCK\",\"clause\":\"§4.3\",\"operator\":\"LTE\",\"targetValue\":\"5\",\"unit\":\"min\"}");
		assertThat(owner.queryForObject("select detail from audit_event where review_id = ?", String.class, id))
			.isEqualTo("Agreement CNT-002 v1.");
	}

	// Shared policy

	@Test
	void confirmsAFrozenPolicyOnlyIfItIsIdentical() throws Exception {
		Seed first = review("Client A", "PC-1");
		Seed second = transaction.execute(status -> SchemaFixture.sharePolicy(owner, first));
		assertThat(confirm(first, body(first)).statusCode()).isEqualTo(200);

		Map<String, Object> before = contents();
		ObjectNode changed = body(second);
		rule(changed, "LOCK").put("targetValue", "10");
		rule(changed, "DISK").put("clause", "Section 5");
		assertRejected(confirm(second, changed), "LOCK", "DISK");
		assertThat(contents()).isEqualTo(before);

		assertThat(confirm(second, body(second)).statusCode()).isEqualTo(200);
		assertThat(owner.queryForObject("select count(*) from audit_event", Integer.class)).isEqualTo(2);
		assertThat(reviewRow(first)).containsEntry("revision", 1L);
	}

	// Invalid input. Nothing may be saved.

	@Test
	void requiresEachControlExactlyOnce() throws Exception {
		Seed seed = review("Client A", "PC-1");
		ObjectNode missing = body(seed);
		((ArrayNode) missing.get("rules")).remove(1);
		assertRejected(seed, missing, "MAIL");

		ObjectNode duplicate = body(seed);
		((ArrayNode) duplicate.get("rules")).add(rule(duplicate, "USB").deepCopy());
		assertRejected(seed, duplicate, "USB");

		ObjectNode replaced = body(seed);
		rule(replaced, "FIREWALL").put("controlCode", "USB");
		assertRejected(seed, replaced, "USB", "FIREWALL");

		ObjectNode unknown = body(seed);
		((ArrayNode) unknown.get("rules")).add(rule(unknown, "USB").deepCopy().put("controlCode", "CAMERA"));
		((ArrayNode) unknown.get("rules")).addNull();
		assertRejected(seed, unknown, "rules");

		ObjectNode none = body(seed);
		none.remove("rules");
		assertRejected(seed, none, "USB", "MAIL", "LOCK", "DISK", "FIREWALL");
	}

	@ParameterizedTest
	@CsvSource(value = { "USB,ENABLED", "MAIL,blocked", "DISK,BLOCKED", "FIREWALL,' ENABLED'", "USB,NULL", "LOCK,0",
			"LOCK,-5", "LOCK,61", "LOCK,05", "LOCK,5.0", "LOCK,''", "LOCK,NULL", "LOCK,five", "LOCK,'5\n'",
			"LOCK,99999999999999999999" }, nullValues = "NULL")
	void rejectsInvalidValues(String control, String value) throws Exception {
		Seed seed = review("Client A", "PC-1");
		ObjectNode body = body(seed);
		rule(body, control).put("targetValue", value);
		assertRejected(seed, body, control);
	}

	@Test
	void rejectsInvalidOperatorsAndClauses() throws Exception {
		Seed seed = review("Client A", "PC-1");
		ObjectNode body = body(seed);
		rule(body, "USB").put("operator", "LTE");
		rule(body, "MAIL").put("clause", "   ");
		rule(body, "LOCK").put("operator", "EQ");
		rule(body, "DISK").put("clause", "x".repeat(201));
		rule(body, "FIREWALL").remove("operator");
		assertRejected(seed, body, "USB", "MAIL", "LOCK", "DISK", "FIREWALL");
	}

	@Test
	void requiresTheAgreementUnderReview() throws Exception {
		Seed seed = review("Client A", "PC-1");
		assertRejected(seed, body(seed).put("version", "CNT-999 v1"), "version");
		assertRejected(seed, body(seed).put("version", (String) null), "version");
		assertRejected(seed, body(seed).put("effectiveDate", "2026-12-02"), "effectiveDate");
		assertRejected(seed, body(seed).put("effectiveDate", "today"), "effectiveDate");
	}

	@Test
	void requiresTheAgreementToApplyOnTheFirstDay() throws Exception {
		Seed seed = review("Client A", "PC-1");
		owner.update("update assignment set start_date = '2026-11-30'");
		assertRejected(seed, body(seed), "effectiveDate");
		owner.update("update assignment set start_date = '2026-12-01'");
		assertThat(confirm(seed, body(seed)).statusCode()).isEqualTo(200);
	}

	@ParameterizedTest
	@ValueSource(strings = { "client_ref", "project_ref" })
	void rejectsAPolicyOfAnotherClientOrProject(String column) throws Exception {
		Seed seed = review("Client A", "PC-1");
		owner.update("update assignment set " + column + " = 'Other'");
		assertRejected(seed, body(seed), "version");
	}

	@Test
	void requiresBothDeclarations() throws Exception {
		Seed seed = review("Client A", "PC-1");
		assertRejected(seed, body(seed).put("assignmentVerified", false), "assignmentVerified");
		assertRejected(seed, body(seed).put("requirementsReviewed", false), "requirementsReviewed");
		ObjectNode neither = body(seed);
		neither.remove(List.of("assignmentVerified", "requirementsReviewed"));
		assertRejected(seed, neither, "assignmentVerified", "requirementsReviewed");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "{", "null", "[]", "{\"rules\":5}" })
	void rejectsUnreadableBodies(String body) throws Exception {
		Seed seed = review("Client A", "PC-1");
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"0\"";
		assertError(browser.send("PUT", path(seed.review()), body), 422, "REQUEST", "M06");
		assertUntouched(seed);
	}

	// Access

	@Test
	void refusesRequestsWithoutSessionTokenOrOwnership() throws Exception {
		Seed seed = review("Client A", "PC-1");
		Browser stranger = anonymous();
		stranger.open();
		stranger.ifMatch = "\"0\"";
		assertError(stranger.send("PUT", path(seed.review()), body(seed).toString()), 401, "AUTH", "M01");

		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"0\"";
		String token = browser.csrfToken;
		for (String wrong : new String[] { null, "wrong" }) {
			browser.csrfToken = wrong;
			assertError(browser.send("PUT", path(seed.review()), body(seed).toString()), 403, "DENIED", "M02");
		}
		browser.csrfToken = token;
		assertError(browser.send("PUT", path(seed.review() + 1000), body(seed).toString()), 404, "MISSING", "M03");
		assertError(browser.send("PUT", path("abc"), body(seed).toString()), 404, "MISSING", "M03");
		assertUntouched(seed);
	}

	@Test
	void hidesTheReviewOfAnotherOfficer() throws Exception {
		Seed seed = review("Client A", "PC-1");
		transferToAnotherOfficer(seed);
		// Even an outdated revision or wrong input must not reveal that the review exists.
		Browser browser = signedIn("test_officer");
		for (String revision : List.of("\"0\"", "\"7\"")) {
			browser.ifMatch = revision;
			assertError(browser.send("PUT", path(seed.review()), "{}"), 404, "MISSING", "M03");
			assertError(browser.send("PUT", path(seed.review()), body(seed).toString()), 404, "MISSING", "M03");
		}
		assertUntouched(seed);
	}

	@Test
	void refusesADeactivatedOfficer() throws Exception {
		Seed seed = review("Client A", "PC-1");
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"0\"";
		owner.update("update officer set active = false");
		assertError(browser.send("PUT", path(seed.review()), body(seed).toString()), 401, "AUTH", "M01");
		assertUntouched(seed);
	}

	// Revision and status

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "\"3\"", "4", "\"5\"", "W/\"4\"", "*", "\"\"", "\"-4\"", "\"99999999999999999999\"" })
	void requiresTheCurrentRevision(String ifMatch) throws Exception {
		Seed seed = review("Client A", "PC-1");
		owner.update("update review set revision = 4");
		Map<String, Object> before = contents();
		Browser browser = signedIn("test_officer");
		browser.ifMatch = ifMatch;
		HttpResponse<String> response = browser.send("PUT", path(seed.review()), body(seed).toString());
		assertError(response, 409, "STALE", "M09");
		assertThat(json(response).get("revision").asLong()).isEqualTo(4);
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void confirmsOnlyOnce() throws Exception {
		Seed seed = review("Client A", "PC-1");
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"0\"";
		String body = body(seed).toString();
		assertThat(browser.send("PUT", path(seed.review()), body).statusCode()).isEqualTo(200);
		Map<String, Object> confirmed = contents();
		HttpResponse<String> repeated = browser.send("PUT", path(seed.review()), body);
		assertError(repeated, 409, "STALE", "M09");
		assertThat(json(repeated).get("revision").asLong()).isEqualTo(1);
		browser.ifMatch = "\"1\"";
		assertError(browser.send("PUT", path(seed.review()), body), 409, "STATE", "M08");
		assertThat(contents()).isEqualTo(confirmed);
	}

	// Concurrency

	@Test
	void acceptsOneOfSeveralSimultaneousSubmissions() throws Exception {
		Seed seed = review("Client A", "PC-1");
		String body = body(seed).toString();
		List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Browser browser = signedIn("test_officer");
			browser.ifMatch = "\"0\"";
			calls.add(() -> browser.send("PUT", path(seed.review()), body));
		}
		List<HttpResponse<String>> responses = whileLocked(
				"select 1 from review where review_id = " + seed.review() + " for update", calls);
		assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(200, 409, 409, 409);
		assertThat(responses).filteredOn(response -> response.statusCode() == 409)
			.allSatisfy(response -> assertError(response, 409, "STALE", "M09"));
		assertThat(reviewRow(seed)).containsEntry("revision", 1L);
		assertThat(owner.queryForObject("select count(*) from audit_event", Integer.class)).isEqualTo(1);
	}

	/** Both officers want another screen lock. The second one must not change what the first one confirmed. */
	@Test
	void letsOneOfTwoReviewsDecideASharedPolicy() throws Exception {
		Seed first = review("Client A", "PC-1");
		Seed second = transaction.execute(status -> SchemaFixture.sharePolicy(owner, first));
		List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
		for (Seed seed : List.of(first, second)) {
			ObjectNode body = body(seed);
			rule(body, "LOCK").put("targetValue", seed == first ? "10" : "20");
			Browser browser = signedIn("test_officer");
			browser.ifMatch = "\"0\"";
			calls.add(() -> browser.send("PUT", path(seed.review()), body.toString()));
		}
		List<HttpResponse<String>> responses = whileLocked(
				"select pg_advisory_xact_lock(hashtextextended('policy', " + first.policy() + "))", calls);
		int winner = responses.get(0).statusCode() == 200 ? 0 : 1;
		assertThat(responses.get(winner).statusCode()).isEqualTo(200);
		assertRejected(responses.get(1 - winner), "LOCK");
		assertThat(rules(first)).filteredOn(rule -> rule.get("control_code").equals("LOCK"))
			.extracting(rule -> rule.get("target_value"))
			.containsExactly(winner == 0 ? "10" : "20");
		assertThat(owner.queryForObject("select count(*) from audit_event", Integer.class)).isEqualTo(1);
		assertThat(owner.queryForObject("select sum(revision) from review", Integer.class)).isEqualTo(1);
	}

	/** Holds a lock until every call waits in the database, then releases it. */
	private List<HttpResponse<String>> whileLocked(String lock, List<Callable<HttpResponse<String>>> calls)
			throws Exception {
		try (ExecutorService executor = Executors.newFixedThreadPool(calls.size());
				Connection connection = owner.getDataSource().getConnection();
				Statement statement = connection.createStatement()) {
			connection.setAutoCommit(false);
			statement.execute(lock);
			List<Future<HttpResponse<String>>> results = calls.stream().map(executor::submit).toList();
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while (owner.queryForObject("""
					select count(*) from pg_stat_activity
					where usename = 'policygap_app' and cardinality(pg_blocking_pids(pid)) > 0""",
					Integer.class) < calls.size()) {
				assertThat(System.nanoTime()).as("waiting for the lock").isLessThan(deadline);
				Thread.sleep(20);
			}
			connection.rollback();
			List<HttpResponse<String>> responses = new ArrayList<>();
			for (Future<HttpResponse<String>> result : results) {
				responses.add(result.get(20, TimeUnit.SECONDS));
			}
			return responses;
		}
	}

	// Rollback

	@Test
	void savesNothingIfTheAuditEventFails() throws Exception {
		Seed seed = review("Client A", "PC-1");
		ObjectNode body = body(seed);
		rule(body, "LOCK").put("targetValue", "10");
		Map<String, Object> before = contents();
		owner.execute("alter table audit_event add constraint test_failure check (action <> 'POLICY_CONFIRMED')");
		try {
			HttpResponse<String> response = confirm(seed, body);
			assertError(response, 500, "SAVE", "M11");
			assertThat(response.body()).doesNotContain("test_failure", "audit_event", "constraint");
			assertThat(contents()).isEqualTo(before);
		}
		finally {
			owner.execute("alter table audit_event drop constraint test_failure");
		}
		assertThat(confirm(seed, body).statusCode()).isEqualTo(200);
	}

	// Helpers

	private static String path(Object id) {
		return "/api/v1/reviews/" + id + "/policy";
	}

	/** Confirms the seeded rules as they are. */
	private ObjectNode body(Seed seed) {
		ObjectNode body = JsonMapper.shared().createObjectNode();
		body.put("version", Long.toString(seed.policy())).put("effectiveDate", "2026-12-01");
		ArrayNode rules = body.putArray("rules");
		rules(seed).forEach(row -> rules.addObject()
			.put("controlCode", (String) row.get("control_code"))
			.put("clause", (String) row.get("clause"))
			.put("operator", (String) row.get("operator"))
			.put("targetValue", (String) row.get("target_value")));
		return body.put("assignmentVerified", true).put("requirementsReviewed", true);
	}

	private static ObjectNode rule(ObjectNode body, String control) {
		for (JsonNode rule : body.get("rules")) {
			if (rule.path("controlCode").asString("").equals(control)) {
				return (ObjectNode) rule;
			}
		}
		throw new AssertionError(control);
	}

	private HttpResponse<String> confirm(Seed seed, ObjectNode body) throws Exception {
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"0\"";
		return browser.send("PUT", path(seed.review()), body.toString());
	}

	private void assertRejected(Seed seed, ObjectNode body, String... fields) throws Exception {
		assertRejected(confirm(seed, body), fields);
		assertUntouched(seed);
	}

	private static void assertRejected(HttpResponse<String> response, String... fields) {
		assertError(response, 422, "POLICY", "M04");
		List<String> found = new ArrayList<>();
		json(response).get("fields").forEach((Consumer<JsonNode>) field -> found.add(field.asString()));
		assertThat(found).containsExactlyInAnyOrder(fields);
	}

	private void assertUntouched(Seed seed) {
		assertThat(reviewRow(seed)).containsEntry("status", "REVIEW_REQUIREMENTS")
			.containsEntry("confirmed_at", null)
			.containsEntry("revision", 0L);
		assertThat(rules(seed)).extracting(rule -> rule.get("target_value"))
			.containsExactlyElementsOf(new ArrayList<Object>(SchemaFixture.TARGETS.values()));
		assertThat(owner.queryForObject("select count(*) from audit_event", Integer.class)).isZero();
	}

	private Map<String, Object> reviewRow(Seed seed) {
		return owner.queryForMap("select * from review where review_id = ?", seed.review());
	}

	private List<Map<String, Object>> rules(Seed seed) {
		return owner.queryForList("select * from rule where policy_id = ? order by rule_id", seed.policy());
	}

}
