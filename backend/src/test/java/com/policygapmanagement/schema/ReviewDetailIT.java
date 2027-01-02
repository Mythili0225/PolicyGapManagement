package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

import com.policygapmanagement.Browser;
import com.policygapmanagement.entity.Rule;
import com.policygapmanagement.repository.ReviewRepository;
import com.policygapmanagement.repository.RuleRepository;
import com.policygapmanagement.sampledata.SampleDataRegistration;
import com.policygapmanagement.schema.SchemaFixture.Run;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;

/** Reads one review (A05) over HTTP from a temporary database. */
@ExtendWith(OutputCaptureExtension.class)
class ReviewDetailIT extends ReviewApiTestSupport {

	private static final String REVIEWS = "/api/v1/reviews/";

	@Autowired
	private ReviewRepository reviews;

	@Autowired
	private EntityManager entities;

	@MockitoSpyBean
	private RuleRepository rules;

	// Sample data

	@Test
	void showsTheApprovedReviewOfClientA() throws Exception {
		JsonNode body = sample("Client A");
		assertThat(body.propertyNames()).containsExactly("reviewId", "status", "revision", "confirmed", "confirmedAt",
				"assignment", "policy", "settings", "latestRun", "request", "evidence",
				"initialRun", "acceptedEvidence", "approvalChecks", "approval");
		assertThat(body.get("status").asString()).isEqualTo("APPROVED");
		assertThat(body.get("revision").asLong()).isEqualTo(3);
		assertThat(body.get("confirmed").asBoolean()).isTrue();
		assertThat(body.get("confirmedAt").asString()).isEqualTo(owner.queryForObject("""
				select to_char(confirmed_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"') from review
				where status = 'APPROVED'""", String.class));
		assertThat(body.get("assignment").toString()).isEqualTo("""
				{"clientRef":"Client A","projectRef":"PRJ-001",\
				"projectName":{"en":"ERP Development","ja":"ERPシステム開発"},\
				"employeeRef":"EMP-002","employeeName":{"en":"Aoi Yamada","ja":"山田 葵"},"deviceRef":"PC-002",\
				"startDate":"2026-12-01","endDate":null}""");
		assertThat(body.at("/policy/version").asString()).isEqualTo("CNT-001 v1");
		assertThat(body.at("/policy/frozen").asBoolean()).isTrue();
		assertThat(body.at("/policy/effectiveDate").asString()).isEqualTo("2026-11-01");
		assertThat(texts(body.at("/policy/rules"), "controlCode", "operator", "targetValue")).containsExactly(
				"USB EQ ALLOWED", "MAIL EQ BLOCKED", "LOCK LTE 10", "DISK EQ ENABLED", "FIREWALL EQ ENABLED");
		assertThat(texts(body.get("settings"), "controlCode", "observedValue")).containsExactly("USB ALLOWED",
				"MAIL BLOCKED", "LOCK 10", "DISK ENABLED", "FIREWALL ENABLED");
		assertThat(body.at("/latestRun/runNo").asInt()).isEqualTo(1);
		assertThat(body.at("/latestRun/passedCount").asInt()).isEqualTo(5);
		assertThat(body.at("/latestRun/requiredCount").asInt()).isEqualTo(5);
		assertThat(texts(body.at("/latestRun/findings"), "controlCode", "outcome")).containsExactly("USB PASS",
				"MAIL PASS", "LOCK PASS", "DISK PASS", "FIREWALL PASS");
		assertThat(body.get("request").isNull()).isTrue();
		assertThat(body.get("evidence").toString()).isEqualTo("[]");
		assertThat(body.get("initialRun")).isEqualTo(body.get("latestRun"));
		assertThat(body.get("acceptedEvidence").toString()).isEqualTo("[]");
		assertThat(texts(body.get("approvalChecks"), "code", "passed")).containsExactly("REQUIREMENTS_CONFIRMED true",
				"CONTROLS_PASSED true", "CORRECTIONS_CLOSED true", "EVIDENCE_REVIEWED true");
		assertThat(body.get("approval").toString()).isEqualTo("{\"runId\":" + body.at("/latestRun/runId").asLong()
				+ ",\"approvedBy\":{\"en\":\"Misaki Sato\",\"ja\":\"佐藤 美咲\"},\"approvedAt\":\"2026-11-17T01:30:00Z\"}");
	}

	@Test
	void showsTheUnassessedReviewOfClientB() throws Exception {
		JsonNode body = sample("Client B");
		assertThat(body.get("status").asString()).isEqualTo("REVIEW_REQUIREMENTS");
		assertThat(body.get("revision").asLong()).isZero();
		assertThat(body.get("confirmed").asBoolean()).isFalse();
		assertThat(body.get("confirmedAt").isNull()).isTrue();
		assertThat(body.get("assignment").toString()).isEqualTo("""
				{"clientRef":"Client B","projectRef":"PRJ-002",\
				"projectName":{"en":"Banking System","ja":"銀行システム開発"},\
				"employeeRef":"EMP-001","employeeName":{"en":"Arjun","ja":"アルジュン"},"deviceRef":"PC-001",\
				"startDate":"2027-01-12","endDate":null}""");
		assertThat(body.at("/policy/version").asString()).isEqualTo("CNT-002 v1");
		assertThat(body.at("/policy/frozen").asBoolean()).isFalse();
		assertThat(texts(body.at("/policy/rules"), "controlCode", "targetValue")).containsExactly("USB BLOCKED",
				"MAIL BLOCKED", "LOCK 5", "DISK ENABLED", "FIREWALL ENABLED");
		assertThat(body.get("settings").toString()).isEqualTo("[]");
		assertThat(body.get("latestRun").isNull()).isTrue();
		assertThat(body.get("request").isNull()).isTrue();
		assertThat(body.get("evidence").toString()).isEqualTo("[]");
		assertThat(body.get("initialRun").isNull()).isTrue();
		assertThat(texts(body.get("approvalChecks"), "passed")).containsOnly("false").hasSize(4);
		assertThat(body.get("approval").isNull()).isTrue();
	}

	private JsonNode sample(String client) throws Exception {
		new SampleDataRegistration(owner.getDataSource()).register(PASSWORD);
		long id = owner.queryForObject("""
				select review_id from review join assignment using (assignment_id) where client_ref = ?""", Long.class,
				client);
		Browser browser = signedIn("officer_demo");
		HttpResponse<String> response = browser.send("GET", REVIEWS + id, null);
		assertThat(response.body()).doesNotContain("officer", "assword", "bcrypt", "loginName");
		assertThat(json(response).get("reviewId").asLong()).isEqualTo(id);
		return json(response);
	}

	// Access

	@Test
	void refusesAnonymousRequests() throws Exception {
		Seed seed = review("Client A", "PC-1");
		assertError(anonymous().send("GET", REVIEWS + seed.review(), null), 401, "AUTH", "M01");
		assertError(anonymous().send("GET", REVIEWS + "abc", null), 401, "AUTH", "M01");
	}

	@Test
	void endsTheSessionOfADeactivatedOfficer() throws Exception {
		Seed seed = review("Client A", "PC-1");
		Browser browser = signedIn("test_officer");
		owner.update("update officer set active = false");
		assertError(browser.send("GET", REVIEWS + seed.review(), null), 401, "AUTH", "M01");
		owner.update("update officer set active = true");
		assertError(browser.send("GET", REVIEWS + seed.review(), null), 401, "AUTH", "M01");
	}

	/** Both get the same answer, so nobody can find out which reviews exist. */
	@Test
	void answersAlikeForAnotherOfficersReviewAndAMissingOne() throws Exception {
		Seed other = SchemaFixture.seed(owner, "Client B");
		Browser browser = signedIn("test_officer");
		assertError(browser.send("GET", REVIEWS + other.review(), null), 404, "MISSING", "M03");
		assertError(browser.send("GET", REVIEWS + other.review() + "?officerId=" + other.officer(), null), 404,
				"MISSING", "M03");
		assertError(browser.send("GET", REVIEWS + (other.review() + 1000), null), 404, "MISSING", "M03");
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "-1", "abc", "1.5", "99999999999999999999", "%20", "1'--" })
	void rejectsInvalidIds(String id) throws Exception {
		review("Client A", "PC-1");
		assertError(signedIn("test_officer").send("GET", REVIEWS + id, null), 404, "MISSING", "M03");
	}

	// Optional values

	@Test
	void replacesMissingNames() throws Exception {
		Seed seed = review("Client A", "PC-1");
		Browser browser = signedIn("test_officer");
		owner.update("update assignment set project_name = null, project_name_ja = null, employee_name_ja = null");
		JsonNode assignment = detail(browser, seed).get("assignment");
		assertThat(assignment.get("projectName").toString()).isEqualTo("{\"en\":\"PRJ\",\"ja\":\"PRJ\"}");
		assertThat(assignment.get("employeeName").toString())
			.isEqualTo("{\"en\":\"Test Employee\",\"ja\":\"Test Employee\"}");
		owner.update("update assignment set project_name_ja = '試験計画', end_date = '2027-03-31'");
		assignment = detail(browser, seed).get("assignment");
		assertThat(assignment.at("/projectName/en").asString()).isEqualTo("試験計画");
		assertThat(assignment.get("endDate").asString()).isEqualTo("2027-03-31");
	}

	@Test
	void showsAnIncompleteDraft() throws Exception {
		Seed seed = review("Client A", "PC-1");
		SchemaFixture.confirm(owner, seed);
		owner.update("insert into setting (review_id, rule_id) values (?, ?)", seed.review(),
				seed.rules().get("FIREWALL"));
		owner.update("""
				insert into setting (review_id, rule_id, observed_value, source, observed_at)
				values (?, ?, 'ALLOWED', 'IT sample', '2026-12-27T09:00:00+09:00')""", seed.review(),
				seed.rules().get("USB"));
		JsonNode body = detail(signedIn("test_officer"), seed);
		assertThat(body.get("settings").toString()).isEqualTo("""
				[{"controlCode":"USB","observedValue":"ALLOWED","source":"IT sample","observedAt":"2026-12-27T00:00:00Z","verified":true},\
				{"controlCode":"FIREWALL","observedValue":null,"source":null,"observedAt":null,"verified":false}]""");
		assertThat(body.get("latestRun").isNull()).isTrue();
	}

	// Association

	@Test
	void takesThePolicyOfTheReviewAndNotAnotherVersion() throws Exception {
		Seed first = review("Client A", "PC-1");
		Seed second = review("Client A", "PC-2");
		owner.update("update rule set target_value = '9' where rule_id = ?", second.rules().get("LOCK"));
		Browser browser = signedIn("test_officer");
		assertThat(detail(browser, first).at("/policy/policyId").asLong()).isEqualTo(first.policy());
		assertThat(detail(browser, first).at("/policy/rules/2/targetValue").asString()).isEqualTo("5");
		assertThat(detail(browser, second).at("/policy/policyId").asLong()).isEqualTo(second.policy());
		assertThat(detail(browser, second).at("/policy/rules/2/targetValue").asString()).isEqualTo("9");
	}

	@Test
	void refusesAPolicyOfAnotherClientOrProject(CapturedOutput output) throws Exception {
		Seed seed = review("Client A", "PC-1");
		Browser browser = signedIn("test_officer");
		for (String change : List.of("client_ref = 'Client X'", "client_ref = 'Client A', project_ref = 'PRJ-X'")) {
			owner.update("update policy set " + change);
			HttpResponse<String> response = browser.send("GET", REVIEWS + seed.review(), null);
			assertError(response, 500, "SAVE", "M11");
			assertThat(response.body()).doesNotContain("policy", "Client");
		}
		assertThat(output).contains("The policy of review " + seed.review() + " is for another client or project");
	}

	// Corrections

	@Test
	void followsARequestFromTheFirstGapToTheRecheck() throws Exception {
		Seed seed = review("Client A", "PC-TEST");
		Run first = transaction.execute(status -> {
			SchemaFixture.confirm(owner, seed);
			return SchemaFixture.run(owner, seed);
		});
		Browser browser = signedIn("test_officer");
		JsonNode body = detail(browser, seed);
		assertThat(body.at("/latestRun/passedCount").asInt()).isEqualTo(4);
		assertThat(texts(body.at("/latestRun/findings"), "controlCode", "outcome")).first().isEqualTo("USB GAP");
		JsonNode request = body.get("request");
		assertThat(request.get("correctionId").asLong()).isEqualTo(first.correction());
		assertThat(request.get("runId").asLong()).isEqualTo(first.run());
		assertThat(request.get("status").asString()).isEqualTo("OPEN");
		assertThat(request.get("dueDate").asString()).isEqualTo("2027-01-05");
		assertThat(request.get("items").toString())
			.isEqualTo("[{\"itemId\":" + first.item() + ",\"controlCode\":\"USB\",\"requestedValue\":\"BLOCKED\",\"previousValue\":\"ALLOWED\"}]");
		// Nothing can be simulated while a response is under review.
		assertThat(request.get("scenarios").isEmpty()).isTrue();
		assertThat(request.at("/response/decision").asString()).isEqualTo("PENDING");
		JsonNode report = body.at("/evidence/0");
		assertThat(report.propertyNames()).containsExactly("evidenceId", "controlCode", "deviceRef", "tester",
				"testedAt", "procedure", "observedValue", "result", "openedAt", "reviewedAt");
		assertThat(report.get("evidenceId").asLong()).isEqualTo(first.evidence());
		assertThat(report.get("openedAt").isNull()).isTrue();
		assertThat(body.toString()).doesNotContain("blob", ".pdf");

		// IT sends a second version after a return. Only the reports of that version are shown.
		owner.update("update response set decision = 'RETURNED', return_reason = 'Wrong device' where response_id = ?",
				first.response());
		body = detail(browser, seed);
		assertThat(body.at("/request/response/returnReason").asString()).isEqualTo("Wrong device");
		long response = SchemaFixture.response(owner, first.correction(), 2);
		long evidence = SchemaFixture.evidence(owner, response, first.item(), "v2.pdf");
		body = detail(browser, seed);
		assertThat(body.at("/request/response/version").asInt()).isEqualTo(2);
		assertThat(body.at("/request/history").findValuesAsString("version")).containsExactly("2", "1");
		assertThat(body.at("/request/history/0")).isEqualTo(body.at("/request/response"));
		assertThat(body.at("/request/history/1/returnReason").asString()).isEqualTo("Wrong device");
		assertThat(body.get("evidence")).hasSize(1);
		assertThat(body.at("/evidence/0/evidenceId").asLong()).isEqualTo(evidence);

		// After the recheck the request stays visible, closed and tied to the first run.
		Run second = new Run(first.settings(), first.run(), first.findings(), first.correction(), first.item(),
				response, evidence);
		transaction.executeWithoutResult(
				status -> SchemaFixture.acceptAndRecheck(owner, seed, second, 2, SchemaFixture.COMPLIANT));
		body = detail(browser, seed);
		assertThat(body.at("/latestRun/runNo").asInt()).isEqualTo(2);
		assertThat(body.at("/latestRun/passedCount").asInt()).isEqualTo(5);
		assertThat(body.at("/latestRun/findings/0/effectiveValue").asString()).isEqualTo("BLOCKED");
		// The initial value is preserved.
		assertThat(body.at("/settings/0/observedValue").asString()).isEqualTo("ALLOWED");
		assertThat(body.at("/request/runId").asLong()).isEqualTo(first.run());
		assertThat(body.at("/request/status").asString()).isEqualTo("CLOSED");
		assertThat(body.at("/evidence/0/reviewedAt").isNull()).isFalse();
		assertThat(body.at("/initialRun/runId").asLong()).isEqualTo(first.run());
		assertThat(body.at("/initialRun/passedCount").asInt()).isEqualTo(4);
		// Only the accepted version proves the correction.
		assertThat(body.get("acceptedEvidence")).hasSize(1);
		assertThat(body.at("/acceptedEvidence/0/version").asInt()).isEqualTo(2);
		assertThat(body.at("/acceptedEvidence/0/previousValue").asString()).isEqualTo("ALLOWED");
		assertThat(body.at("/acceptedEvidence/0/report")).isEqualTo(body.at("/evidence/0"));
	}

	/** Its own requirements are still open, but the values can no longer change. */
	@Test
	void showsThatAnotherReviewHasFrozenThePolicy() throws Exception {
		Seed seed = review("Client A", "PC-1");
		Seed other = transaction.execute(status -> SchemaFixture.sharePolicy(owner, seed));
		SchemaFixture.confirm(owner, seed);
		JsonNode body = detail(signedIn("test_officer"), other);
		assertThat(body.get("confirmed").asBoolean()).isFalse();
		assertThat(body.at("/policy/frozen").asBoolean()).isTrue();
	}

	// Database access

	@Test
	void readsAConstantNumberOfStatements() throws Exception {
		Seed small = review("Client A", "PC-1");
		Seed full = review("Client B", "PC-TEST");
		transaction.executeWithoutResult(status -> {
			SchemaFixture.confirm(owner, full);
			Run run = SchemaFixture.run(owner, full);
			SchemaFixture.markReviewed(owner, full, run.evidence());
		});
		Browser browser = signedIn("test_officer");
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.clear();
		detail(browser, small);
		// Account, review, latest run, request, whether the policy is frozen, rules and settings.
		assertThat(statistics.getPrepareStatementCount()).isEqualTo(7);
		statistics.clear();
		detail(browser, full);
		// Also findings, latest response, requested items, reports, marks, accepted reports and two approval checks.
		assertThat(statistics.getPrepareStatementCount()).isEqualTo(14);
	}

	@Test
	void changesNothing() throws Exception {
		Seed approved = review("Client A", "PC-1");
		approve(approved);
		Seed unassessed = review("Client B", "PC-2");
		Seed gaps = review("Client C", "PC-3");
		firstRun(gaps, SchemaFixture.USB_GAP);
		Browser browser = signedIn("test_officer");
		Map<String, Object> before = contents();
		for (Seed seed : List.of(approved, unassessed, gaps)) {
			long revision = detail(browser, seed).get("revision").asLong();
			assertThat(detail(browser, seed).get("revision").asLong()).isEqualTo(revision);
		}
		browser.send("GET", REVIEWS + "0", null);
		assertThat(contents()).isEqualTo(before);
		assertThat(reviews.findByIdAndOfficerId(unassessed.review(), officer).orElseThrow().getRevision()).isZero();
	}

	/** The officer's next command sends this revision, so it must describe the details shown with it. */
	@Test
	void returnsOneConsistentState() throws Exception {
		Seed seed = review("Client A", "PC-1");
		Browser browser = signedIn("test_officer");
		doAnswer(call -> {
			owner.update("update rule set clause = 'Changed' where policy_id = ?", seed.policy());
			owner.update("update review set revision = revision + 1");
			// The spied repository cannot call its original method. This reads in the same transaction.
			return entities.createQuery("from Rule where policy.id = :policy", Rule.class)
				.setParameter("policy", seed.policy())
				.getResultList();
		}).when(rules).findByPolicyId(seed.policy());
		JsonNode during = detail(browser, seed);
		assertThat(during.get("revision").asLong()).isZero();
		assertThat(during.at("/policy/rules/0/clause").asString()).isEqualTo("Section 4");
		reset(rules);
		JsonNode after = detail(browser, seed);
		assertThat(after.get("revision").asLong()).isEqualTo(1);
		assertThat(after.at("/policy/rules/0/clause").asString()).isEqualTo("Changed");
	}

	private static JsonNode detail(Browser browser, Seed seed) throws Exception {
		HttpResponse<String> response = browser.send("GET", REVIEWS + seed.review(), null);
		assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
		return json(response);
	}

	/** The chosen fields of every element, separated by spaces. */
	private static List<String> texts(JsonNode array, String... fields) {
		return StreamSupport.stream(array.spliterator(), false)
			.map(node -> Stream.of(fields).map(field -> node.get(field).asString()).collect(Collectors.joining(" ")))
			.toList();
	}

}
