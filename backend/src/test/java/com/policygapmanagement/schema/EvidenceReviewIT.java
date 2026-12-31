package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.policygapmanagement.Browser;
import com.policygapmanagement.exception.StorageUnavailableException;
import com.policygapmanagement.schema.SchemaFixture.Seed;
import com.policygapmanagement.service.EvidenceStorage;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/** Reads, marks, returns and accepts evidence (A10 to A13) over HTTP, with temporary storage. */
class EvidenceReviewIT extends ReviewApiTestSupport {

	private static final String OPEN = "{\"action\":\"OPEN\"}";

	private static final String REVIEW = "{\"action\":\"REVIEW\"}";

	private static final String REASON = "{\"reason\":\"The report is not usable.\"}";

	@MockitoSpyBean
	private EvidenceStorage storage;

	private Browser browser;

	private Seed seed;

	private long correction;

	private long response;

	/** The reports of the latest response: USB, MAIL and LOCK. */
	private List<Long> reports;

	/** Three gaps and an open request, at revision 2. */
	@BeforeEach
	void openRequest() throws Exception {
		seed = review("Client B", "PC-001");
		firstRun(seed, CorrectionIT.CLIENT_B);
		browser = signedIn("test_officer");
		request();
	}

	private void request() throws Exception {
		long run = owner.queryForObject("select max(run_id) from assessment", Long.class);
		correction = json(command("POST", "/api/v1/reviews/" + seed.review() + "/corrections", """
				{"runId":%d,"ownerTeam":"IT","dueDate":"2099-01-05","instructions":"Fix all."}""".formatted(run), 201))
			.get("correctionId")
			.asLong();
	}

	private void respond(String scenario) throws Exception {
		JsonNode answer = json(command("POST", "/api/v1/corrections/" + correction + "/simulate",
				"{\"scenario\":\"" + scenario + "\"}", 201));
		response = answer.get("responseId").asLong();
		reports = new ArrayList<>();
		answer.get("evidenceIds").forEach(id -> reports.add(id.asLong()));
	}

	// A10

	@Test
	void showsTheStoredReport() throws Exception {
		respond("ALL_FIXED");
		Map<String, Object> before = contents();
		for (long report : reports) {
			HttpResponse<byte[]> answer = browser.send("GET", "/api/v1/evidence/" + report, null,
					BodyHandlers.ofByteArray());
			assertThat(answer.statusCode()).isEqualTo(200);
			assertThat(answer.headers().firstValue("Content-Type")).hasValue("application/pdf");
			assertThat(answer.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store", "private");
			assertThat(answer.headers().firstValue("Content-Disposition"))
				.hasValue("inline; filename=\"evidence-" + report + ".pdf\"");
			String key = key(report);
			assertThat(answer.headers().map().toString()).doesNotContain(key, "teststorage", "blob");
			assertThat(answer.body()).isEqualTo(files().get(key));
			try (PDDocument document = Loader.loadPDF(answer.body())) {
				assertThat(new PDFTextStripper().getText(document)).contains("SIMULATED EVIDENCE", "架空の証跡",
						"PC-001");
			}
		}
		// Reading alone neither opens nor reviews a report.
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void hidesReportsFromOthers() throws Exception {
		respond("ALL_FIXED");
		assertError(anonymous().send("GET", report(0), null), 401, "AUTH", "M01");
		assertError(browser.send("GET", "/api/v1/evidence/999999", null), 404, "MISSING", "M03");
		assertError(browser.send("GET", "/api/v1/evidence/abc", null), 404, "MISSING", "M03");
		transferToAnotherOfficer(seed);
		assertError(browser.send("GET", report(0), null), 404, "MISSING", "M03");
		owner.update("update officer set active = false where login_name = 'test_officer'");
		assertError(browser.send("GET", report(0), null), 401, "AUTH", "M01");
	}

	@Test
	void tellsAMissingFileFromAnOutage() throws Exception {
		respond("ALL_FIXED");
		String key = key(reports.getFirst());
		storage.delete(key);
		HttpResponse<String> missing = browser.send("GET", report(0), null);
		assertError(missing, 404, "MISSING", "M03");
		doThrow(new StorageUnavailableException("Test failure at http://storage.example/" + key, null)).when(storage)
			.read(any());
		HttpResponse<String> outage = browser.send("GET", report(1), null);
		assertError(outage, 503, "STORAGE", "M10");
		assertThat(missing.body() + outage.body()).doesNotContain(key, "http", "Test failure", "blob");
		reset(storage);
		assertThat(browser.send("GET", report(1), null).statusCode()).isEqualTo(200);
	}

	// A11

	/** AC-09. The numbers follow the example of the Detailed Design: two writes for each report. */
	@Test
	void marksEachReportInTwoSteps() throws Exception {
		respond("ALL_FIXED");
		Map<String, Object> before = contents();
		Instant start = Instant.now().minusMillis(1);
		JsonNode opened = json(mark(0, OPEN, 200));
		assertThat(opened.propertyNames()).containsExactly("reviewId", "revision", "evidenceId", "openedAt",
				"reviewedAt");
		assertThat(opened.get("revision").asLong()).isEqualTo(4);
		assertThat(opened.get("reviewedAt").isNull()).isTrue();
		assertThat(Instant.parse(opened.get("openedAt").asString())).isBetween(start, Instant.now());
		// Opening is not reviewing.
		assertUnchanged(() -> assertError(post("accept", null), 409, "EVIDENCE", "M07"));

		JsonNode reviewed = json(mark(0, REVIEW, 200));
		assertThat(reviewed.get("revision").asLong()).isEqualTo(5);
		assertThat(reviewed.get("openedAt")).isEqualTo(opened.get("openedAt"));
		assertThat(reviewed.get("reviewedAt").isNull()).isFalse();

		// Nothing else changes, and nothing is decided.
		Map<String, Object> after = contents();
		for (String table : List.of("response", "correction", "evidence", "assessment", "finding", "approval")) {
			assertThat(after.get(table)).as(table).isEqualTo(before.get(table));
		}
		assertThat(status()).isEqualTo("REVIEW_EVIDENCE");
		assertThat(audit()).containsExactly(
				"OPENED OFFICER SUCCESS Request %d, response version 1, report %d USB.".formatted(correction,
						reports.getFirst()),
				"REVIEWED OFFICER SUCCESS Request %d, response version 1, report %d USB.".formatted(correction,
						reports.getFirst()));
		assertThat(detail().at("/evidence/0/reviewedAt")).isEqualTo(reviewed.get("reviewedAt"));
		assertThat(detail().at("/evidence/1/openedAt").isNull()).isTrue();

		mark(1, OPEN, 200);
		mark(1, REVIEW, 200);
		assertUnchanged(() -> assertError(post("accept", null), 409, "EVIDENCE", "M07"));
	}

	@Test
	void requiresOpeningBeforeReviewingAndRepeatsNothing() throws Exception {
		respond("ALL_FIXED");
		assertUnchanged(() -> assertError(mark(0, REVIEW, 409), 409, "EVIDENCE", "M07"));
		mark(0, OPEN, 200);
		assertUnchanged(() -> assertError(mark(0, OPEN, 409), 409, "STATE", "M08"));
		mark(0, REVIEW, 200);
		assertUnchanged(() -> {
			assertError(mark(0, REVIEW, 409), 409, "STATE", "M08");
			assertError(mark(0, OPEN, 409), 409, "STATE", "M08");
		});
	}

	@ParameterizedTest
	@ValueSource(strings = { "{}", "{\"action\":null}", "{\"action\":\"open\"}", "{\"action\":\"ACCEPT\"}", "{" })
	void rejectsUnknownActions(String body) throws Exception {
		respond("ALL_FIXED");
		assertUnchanged(() -> assertError(mark(0, body, 422), 422, "REQUEST", "M06"));
	}

	/** A mark belongs to one officer, so the next one cannot continue it. */
	@Test
	void doesNotTakeOverTheMarksOfAnotherOfficer() throws Exception {
		respond("ALL_FIXED");
		markAll();
		long other = SchemaFixture.insert(owner, """
				insert into officer (login_name, password_hash, role, active)
				values ('other_officer', 'unusable', 'SECURITY_OFFICER', true) returning officer_id""");
		owner.update("update evidence_review set officer_id = ?, reviewed_at = null", other);
		assertUnchanged(() -> assertError(mark(0, REVIEW, 409), 409, "EVIDENCE", "M07"));
		owner.update("update evidence_review set reviewed_at = now()");
		assertUnchanged(() -> assertError(post("accept", null), 409, "EVIDENCE", "M07"));
	}

	// A12

	/** AC-10 */
	@Test
	void returnsAReportOfAnotherDeviceForReplacement() throws Exception {
		respond("WRONG_DEVICE");
		assertThat(detail().get("evidence").findValuesAsString("deviceRef")).containsExactly("PC-999", "PC-001",
				"PC-001");
		try (PDDocument document = Loader.loadPDF(files().get(key(reports.getFirst())))) {
			assertThat(new PDFTextStripper().getText(document)).contains("PC-999", "SIMULATED EVIDENCE");
		}
		// Even fully reviewed, it is not accepted.
		markAll();
		assertUnchanged(() -> {
			HttpResponse<String> refused = post("accept", null);
			assertError(refused, 409, "EVIDENCE", "M07");
			assertThat(refused.body()).doesNotContain("PC-");
		});

		long first = response;
		List<Long> firstReports = reports;
		Map<String, Object> before = contents();
		Map<String, byte[]> filesBefore = files();
		JsonNode returned = json(command("POST", path("return"),
				"{\"reason\":\"  The USB test identifies another device.\\r\\n別の端末です。 \"}", 200));
		String reason = "The USB test identifies another device.\n別の端末です。";
		assertThat(returned.propertyNames()).containsExactly("reviewId", "status", "revision", "responseId", "version",
				"request");
		assertThat(returned.get("status").asString()).isEqualTo("IN_PROGRESS");
		assertThat(returned.get("revision").asLong()).isEqualTo(10);
		assertThat(returned.get("version").asInt()).isEqualTo(1);
		assertThat(returned.at("/request/status").asString()).isEqualTo("OPEN");
		assertThat(returned.at("/request/response/decision").asString()).isEqualTo("RETURNED");
		assertThat(returned.at("/request/response/returnReason").asString()).isEqualTo(reason);
		assertThat(returned.at("/request/scenarios").toString())
			.isEqualTo("[\"ALL_FIXED\",\"LOCK_6\",\"WRONG_DEVICE\"]");
		assertThat(detail().get("request")).isEqualTo(returned.get("request"));
		assertThat(audit().getLast()).isEqualTo("RETURNED OFFICER SUCCESS Request " + correction
				+ ", response version 1. Reason: " + reason);
		// No new assessment. The request, the reports and their marks stay as they were.
		Map<String, Object> after = contents();
		for (String table : List.of("assessment", "finding", "correction", "evidence", "evidence_review", "approval")) {
			assertThat(after.get(table)).as(table).isEqualTo(before.get(table));
		}
		assertUnchanged(() -> {
			assertError(post("accept", null), 409, "STATE", "M08");
			assertError(post("return", REASON), 409, "STATE", "M08");
		});

		respond("ALL_FIXED");
		assertThat(detail().at("/request/history").findValuesAsString("version")).containsExactly("2", "1");
		assertThat(detail().get("evidence").findValuesAsString("deviceRef")).containsOnly("PC-001");
		assertThat(files()).containsAllEntriesOf(filesBefore);
		// The replacement needs its own review.
		assertUnchanged(() -> assertError(post("accept", null), 409, "EVIDENCE", "M07"));
		// The returned version can still be read, but no longer be marked or decided.
		assertThat(browser.send("GET", "/api/v1/evidence/" + firstReports.getFirst(), null).statusCode())
			.isEqualTo(200);
		assertUnchanged(() -> {
			assertError(command("PUT", "/api/v1/evidence/" + firstReports.getFirst() + "/review", OPEN, 409), 409,
					"STATE", "M08");
			for (String action : List.of("accept", "return")) {
				assertError(command("POST", "/api/v1/responses/" + first + "/" + action, REASON, 409), 409, "STATE",
						"M08");
			}
		});
		markAll();
		assertThat(json(command("POST", path("accept"), null, 201)).get("passedCount").asInt()).isEqualTo(5);
		assertThat(owner.queryForList("select decision from response order by version", String.class))
			.containsExactly("RETURNED", "ACCEPTED");
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", " \n　 ", "a\u0000b", "a\u0007b" })
	void requiresAReason(String reason) throws Exception {
		respond("ALL_FIXED");
		assertReasonRejected(reason);
	}

	@Test
	void limitsTheReasonTo500Characters() throws Exception {
		respond("ALL_FIXED");
		assertReasonRejected("理".repeat(501));
		// Characters, not UTF-16 units.
		String longest = "𠮷".repeat(500);
		command("POST", path("return"), reason(" " + longest + " "), 200);
		assertThat(owner.queryForObject("select return_reason from response", String.class)).isEqualTo(longest);
	}

	private void assertReasonRejected(String reason) throws Exception {
		assertUnchanged(() -> {
			HttpResponse<String> answer = post("return", reason(reason));
			assertError(answer, 422, "REQUEST", "M06");
			assertThat(json(answer).get("fields").toString()).isEqualTo("[\"reason\"]");
		});
	}

	private static String reason(String reason) {
		return JsonMapper.shared().createObjectNode().put("reason", reason).toString();
	}

	// A13

	@Test
	void acceptsTheCompleteSetAndPassesAllFive() throws Exception {
		respond("ALL_FIXED");
		markAll();
		Map<String, Object> before = contents();
		// Values from the browser are ignored.
		JsonNode answer = json(command("POST", path("accept"),
				"{\"passedCount\":0,\"values\":{\"USB\":\"ALLOWED\"}}", 201));
		assertThat(answer.propertyNames()).containsExactly("reviewId", "status", "revision", "runId", "passedCount",
				"latestRun", "request");
		assertThat(answer.get("status").asString()).isEqualTo("READY_FOR_APPROVAL");
		assertThat(answer.get("revision").asLong()).isEqualTo(10);
		assertThat(answer.get("passedCount").asInt()).isEqualTo(5);
		assertThat(answer.at("/latestRun/runNo").asInt()).isEqualTo(2);
		assertThat(answer.at("/latestRun/findings").findValuesAsString("effectiveValue")).containsExactly("BLOCKED",
				"BLOCKED", "5", "ENABLED", "ENABLED");
		assertThat(answer.at("/latestRun/findings").findValuesAsString("outcome")).containsOnly("PASS").hasSize(5);
		assertThat(answer.at("/request/status").asString()).isEqualTo("CLOSED");
		assertThat(answer.at("/request/response/decision").asString()).isEqualTo("ACCEPTED");
		assertThat(answer.at("/request/items").findValuesAsString("previousValue")).containsExactly("ALLOWED",
				"ALLOWED", "15");

		JsonNode detail = detail();
		assertThat(detail.get("latestRun")).isEqualTo(answer.get("latestRun"));
		assertThat(detail.get("request")).isEqualTo(answer.get("request"));
		assertThat(owner.queryForObject("select response_id from assessment where run_no = 2", Long.class))
			.isEqualTo(response);
		assertThat(audit().subList(audit().size() - 2, audit().size())).containsExactly(
				"ACCEPTED OFFICER SUCCESS Request %d, response version 1. Accepted reports: %d USB, %d MAIL, %d LOCK."
					.formatted(correction, reports.get(0), reports.get(1), reports.get(2)),
				"RUN_SAVED OFFICER SUCCESS Run 2. 5 of 5 passed.");
		// The original values, findings, reports and marks are untouched, and nothing is approved.
		Map<String, Object> after = contents();
		for (String table : List.of("setting", "evidence", "evidence_review", "correction_item", "approval", "rule")) {
			assertThat(after.get(table)).as(table).isEqualTo(before.get(table));
		}
		assertThat((List<Object>) list(after.get("finding"))).containsAll(list(before.get("finding"))).hasSize(10);
		assertThat((List<Object>) list(after.get("assessment"))).containsAll(list(before.get("assessment"))).hasSize(2);

		// The dashboard counts no gaps any more.
		JsonNode item = json(browser.send("GET", "/api/v1/reviews", null)).at("/items/0");
		assertThat(item.get("openGapCount").asInt()).isZero();
		assertThat(item.get("status").asString()).isEqualTo("READY_FOR_APPROVAL");

		// The database agrees that this review could be approved.
		transaction.executeWithoutResult(status -> {
			SchemaFixture.approve(owner, seed, answer.get("runId").asLong());
			status.setRollbackOnly();
		});
	}

	/** AC-11 */
	@Test
	void findsTheRemainingGapAndAllowsAnotherCorrection() throws Exception {
		respond("LOCK_6");
		markAll();
		JsonNode partial = json(command("POST", path("accept"), null, 201));
		assertThat(partial.get("status").asString()).isEqualTo("GAPS_FOUND");
		assertThat(partial.get("passedCount").asInt()).isEqualTo(4);
		assertThat(partial.at("/latestRun/findings").findValuesAsString("outcome")).containsExactly("PASS", "PASS",
				"GAP", "PASS", "PASS");
		assertThat(partial.at("/latestRun/findings/2/reason").asString()).isEqualTo("Observed 6, required at most 5.");
		assertThat(partial.at("/request/status").asString()).isEqualTo("CLOSED");
		assertThat(audit().getLast()).isEqualTo("RUN_SAVED OFFICER SUCCESS Run 2. 4 of 5 passed. Gaps: LOCK.");
		Object firstRuns = contents().get("finding");

		request();
		assertThat(detail().at("/request/items").findValuesAsString("previousValue")).containsExactly("6");
		respond("ALL_FIXED");
		assertThat(reports).hasSize(1);
		markAll();
		JsonNode complete = json(command("POST", path("accept"), null, 201));
		assertThat(complete.get("status").asString()).isEqualTo("READY_FOR_APPROVAL");
		// USB and MAIL keep the values that were accepted in the round before.
		assertThat(complete.at("/latestRun/findings").findValuesAsString("effectiveValue")).containsExactly("BLOCKED",
				"BLOCKED", "5", "ENABLED", "ENABLED");
		assertThat(owner.queryForList("select run_no || ':' || passed_count from assessment order by run_no",
				String.class))
			.containsExactly("1:2", "2:4", "3:5");
		assertThat((List<Object>) list(contents().get("finding"))).containsAll(list(firstRuns)).hasSize(15);
		transaction.executeWithoutResult(status -> {
			SchemaFixture.approve(owner, seed, complete.get("runId").asLong());
			status.setRollbackOnly();
		});
	}

	/** The limit comes from the confirmed agreement. The maximum itself passes. */
	@Test
	void comparesWithTheConfirmedRequirement() throws Exception {
		createOfficer();
		seed = review("Client C", "PC-002");
		owner.update("update rule set target_value = '10' where control_code = 'LOCK'");
		firstRun(seed, SchemaFixture.values("BLOCKED", "BLOCKED", "15", "ENABLED", "ENABLED"));
		browser = signedIn("test_officer");
		request();
		respond("ALL_FIXED");
		markAll();
		JsonNode answer = json(command("POST", path("accept"), null, 201));
		assertThat(answer.at("/latestRun/findings/2/effectiveValue").asString()).isEqualTo("10");
		assertThat(answer.get("status").asString()).isEqualTo("READY_FOR_APPROVAL");
	}

	/** Each change would survive the constraints of the database, so the service has to notice it. */
	@ParameterizedTest
	@ValueSource(strings = { "delete from evidence_review where evidence_id = %1$d;delete from evidence where evidence_id = %1$d",
			"update evidence set device_ref = 'PC-002' where evidence_id = %1$d",
			"update evidence set device_ref = 'pc-001' where evidence_id = %1$d",
			"update evidence set tested_at = now() + interval '1 day' where evidence_id = %1$d",
			"update evidence set observed_value = 'MAYBE' where evidence_id = %1$d",
			"update evidence set result = '  ' where evidence_id = %1$d",
			"update evidence set tester = ' ' where evidence_id = %1$d",
			"update evidence set procedure = ' ' where evidence_id = %1$d",
			"update evidence_review set reviewed_at = null where evidence_id = %1$d",
			"delete from evidence_review where evidence_id = %1$d" })
	void refusesAnUnusableSet(String change) throws Exception {
		respond("ALL_FIXED");
		markAll();
		for (String statement : change.formatted(reports.get(1)).split(";")) {
			assertThat(owner.update(statement)).isEqualTo(1);
		}
		assertUnchanged(() -> assertError(post("accept", null), 409, "EVIDENCE", "M07"));
		// Returning it is still possible.
		command("POST", path("return"), REASON, 200);
	}

	// Access, revision, status, concurrency and rollback

	@Test
	void refusesCommandsWithoutSessionTokenOrOwnership() throws Exception {
		respond("ALL_FIXED");
		markAll();
		String[][] commands = { { "PUT", report(0) + "/review", OPEN }, { "POST", path("return"), REASON },
				{ "POST", path("accept"), null } };
		browser.ifMatch = etag();
		assertUnchanged(() -> {
			Browser stranger = anonymous();
			stranger.open();
			stranger.ifMatch = etag();
			String token = browser.csrfToken;
			for (String[] command : commands) {
				assertError(stranger.send(command[0], command[1], command[2]), 401, "AUTH", "M01");
				browser.csrfToken = null;
				assertError(browser.send(command[0], command[1], command[2]), 403, "DENIED", "M02");
				browser.csrfToken = token;
				String unknown = command[1].replaceAll("\\d{1,}(?=/)", "999999");
				assertError(browser.send(command[0], unknown, command[2]), 404, "MISSING", "M03");
			}
		});
		transferToAnotherOfficer(seed);
		assertUnchanged(() -> {
			for (String[] command : commands) {
				assertError(browser.send(command[0], command[1], command[2]), 404, "MISSING", "M03");
			}
		});
	}

	@Test
	void requiresTheCurrentRevision() throws Exception {
		respond("ALL_FIXED");
		markAll();
		assertUnchanged(() -> {
			for (String old : new String[] { null, "\"1\"", "\"8\"", "9", "*" }) {
				browser.ifMatch = old;
				for (String[] command : new String[][] { { "PUT", report(0) + "/review", OPEN },
						{ "POST", path("return"), REASON }, { "POST", path("accept"), null } }) {
					HttpResponse<String> answer = browser.send(command[0], command[1], command[2]);
					assertError(answer, 409, "STALE", "M09");
					assertThat(json(answer).get("revision").asLong()).isEqualTo(9);
				}
			}
		});
	}

	@Test
	void decidesOnlyOnce() throws Exception {
		respond("ALL_FIXED");
		markAll();
		browser.ifMatch = etag();
		assertThat(browser.send("POST", path("accept"), null).statusCode()).isEqualTo(201);
		assertUnchanged(() -> {
			// The same click again, and one with the new revision.
			assertError(browser.send("POST", path("accept"), null), 409, "STALE", "M09");
			assertError(post("accept", null), 409, "STATE", "M08");
			assertError(post("return", REASON), 409, "STATE", "M08");
			assertError(mark(0, OPEN, 409), 409, "STATE", "M08");
		});
	}

	@ParameterizedTest
	@CsvSource({ "IN_PROGRESS,OPEN", "GAPS_FOUND,OPEN", "READY_FOR_APPROVAL,CLOSED", "APPROVED,CLOSED",
			"REVIEW_EVIDENCE,CLOSED" })
	void requiresAResponseUnderReview(String status, String request) throws Exception {
		respond("ALL_FIXED");
		markAll();
		owner.update("update review set status = ?", status);
		owner.update("update correction set status = ?", request);
		assertUnchanged(() -> {
			assertError(mark(0, OPEN, 409), 409, "STATE", "M08");
			assertError(post("return", REASON), 409, "STATE", "M08");
			assertError(post("accept", null), 409, "STATE", "M08");
		});
	}

	@Test
	void savesOneOfSeveralSimultaneousDecisions() throws Exception {
		respond("ALL_FIXED");
		markAll();
		List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Browser officer = signedIn("test_officer");
			officer.ifMatch = etag();
			String action = i % 2 == 0 ? "accept" : "return";
			calls.add(() -> officer.send("POST", path(action), REASON));
		}
		List<HttpResponse<String>> answers = whileLocked(
				"select 1 from review where review_id = " + seed.review() + " for update", calls);
		assertThat(answers).extracting(HttpResponse::statusCode).filteredOn(status -> status < 300).hasSize(1);
		assertThat(answers).extracting(HttpResponse::statusCode).filteredOn(status -> status == 409).hasSize(3);
		assertThat(owner.queryForObject("select revision from review", Long.class)).isEqualTo(10);
		boolean accepted = status().equals("READY_FOR_APPROVAL");
		assertThat(owner.queryForObject("select decision from response", String.class))
			.isEqualTo(accepted ? "ACCEPTED" : "RETURNED");
		assertThat(count("assessment")).isEqualTo(accepted ? 2 : 1);
		assertThat(audit().stream().filter(event -> event.startsWith("ACCEPTED") || event.startsWith("RETURNED")))
			.hasSize(1);
	}

	@Test
	void savesOneOfSeveralSimultaneousMarks() throws Exception {
		respond("ALL_FIXED");
		List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			Browser officer = signedIn("test_officer");
			officer.ifMatch = etag();
			calls.add(() -> officer.send("PUT", report(0) + "/review", OPEN));
		}
		assertThat(whileLocked("select 1 from review where review_id = " + seed.review() + " for update", calls))
			.extracting(HttpResponse::statusCode)
			.containsExactlyInAnyOrder(200, 409, 409);
		assertThat(count("evidence_review")).isEqualTo(1);
		assertThat(owner.queryForObject("select revision from review", Long.class)).isEqualTo(4);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "accept|finding|outcome <> 'PASS' or effective_value <> '5'",
			"accept|assessment|run_no = 1", "accept|response|decision <> 'ACCEPTED'",
			"accept|correction|status <> 'CLOSED'", "accept|audit_event|action <> 'ACCEPTED'",
			"accept|audit_event|detail not like 'Run 2%'", "accept|review|status <> 'READY_FOR_APPROVAL'",
			"return|response|decision <> 'RETURNED'", "return|audit_event|action <> 'RETURNED'",
			"return|review|status <> 'IN_PROGRESS'" })
	void savesNothingIfOnePartFails(String action, String table, String condition) throws Exception {
		respond("ALL_FIXED");
		markAll();
		owner.execute("alter table " + table + " add constraint test_failure check (" + condition + ") not valid");
		try {
			assertUnchanged(() -> {
				HttpResponse<String> answer = post(action, REASON);
				assertError(answer, 500, "SAVE", "M11");
				assertThat(answer.body()).doesNotContain("test_failure", "constraint", table);
			});
		}
		finally {
			owner.execute("alter table " + table + " drop constraint test_failure");
		}
		assertThat(post(action, REASON).statusCode()).isLessThan(300);
	}

	@Test
	void savesNoMarkWithoutItsAuditEvent() throws Exception {
		respond("ALL_FIXED");
		owner.execute("alter table audit_event add constraint test_failure check (action <> 'OPENED')");
		try {
			assertUnchanged(() -> assertError(mark(0, OPEN, 500), 500, "SAVE", "M11"));
		}
		finally {
			owner.execute("alter table audit_event drop constraint test_failure");
		}
		mark(0, OPEN, 200);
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

	@SuppressWarnings("unchecked")
	private static List<Object> list(Object rows) {
		return (List<Object>) rows;
	}

	private String report(int index) {
		return "/api/v1/evidence/" + reports.get(index);
	}

	private String path(String action) {
		return "/api/v1/responses/" + response + "/" + action;
	}

	private String etag() {
		return "\"" + owner.queryForObject("select revision from review", Long.class) + "\"";
	}

	/** Sends a command with the current revision. */
	private HttpResponse<String> command(String method, String path, String body, int status) throws Exception {
		browser.ifMatch = etag();
		HttpResponse<String> answer = browser.send(method, path, body);
		assertThat(answer.statusCode()).as(answer.body()).isEqualTo(status);
		return answer;
	}

	private HttpResponse<String> post(String action, String body) throws Exception {
		browser.ifMatch = etag();
		return browser.send("POST", path(action), body);
	}

	private HttpResponse<String> mark(int index, String body, int status) throws Exception {
		return command("PUT", report(index) + "/review", body, status);
	}

	private void markAll() throws Exception {
		for (int i = 0; i < reports.size(); i++) {
			mark(i, OPEN, 200);
			mark(i, REVIEW, 200);
		}
	}

	private JsonNode detail() throws Exception {
		return json(browser.send("GET", "/api/v1/reviews/" + seed.review(), null));
	}

	private String status() {
		return owner.queryForObject("select status from review", String.class);
	}

	/** Events since the response, oldest first. */
	private List<String> audit() {
		return owner.queryForList("""
				select action || ' ' || actor_type || ' ' || outcome || ' ' || detail
				from audit_event e join review r using (review_id, officer_id)
				where event_id > (select min(event_id) from audit_event where action = 'RESPONSE_SIMULATED')
				  and action <> 'RESPONSE_SIMULATED' order by event_id""", String.class);
	}

	private String key(long report) {
		return owner.queryForObject("select blob_key from evidence where evidence_id = ?", String.class, report);
	}

	private int count(String table) {
		return owner.queryForObject("select count(*) from " + table, Integer.class);
	}

}
