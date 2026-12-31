package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.function.UnaryOperator;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.policygapmanagement.Browser;
import com.policygapmanagement.exception.StorageUnavailableException;
import com.policygapmanagement.schema.SchemaFixture.Seed;
import com.policygapmanagement.service.EvidenceCleanup;
import com.policygapmanagement.service.EvidenceStorage;
import com.policygapmanagement.service.SimulatedIt;
import com.policygapmanagement.service.TestReport;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/** Simulates IT responses (A09) over HTTP, with a temporary database and a temporary evidence storage. */
class SimulationIT extends ReviewApiTestSupport {

	@MockitoSpyBean
	private EvidenceStorage storage;

	@MockitoSpyBean
	private SimulatedIt it;

	@Autowired
	private EvidenceCleanup cleanup;

	private Seed seed;

	private long correction;

	private Set<String> filesBefore;

	@BeforeEach
	void openRequest() throws Exception {
		open(CorrectionIT.CLIENT_B);
		filesBefore = Set.copyOf(files().keySet());
	}

	private void open(Map<String, String> values) throws Exception {
		seed = review("Client B", "PC-001");
		firstRun(seed, values);
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"1\"";
		long run = owner.queryForObject("select max(run_id) from assessment", Long.class);
		HttpResponse<String> response = browser.send("POST", "/api/v1/reviews/" + seed.review() + "/corrections", """
				{"runId":%d,"ownerTeam":"IT","dueDate":"2099-01-05","instructions":"Fix all."}""".formatted(run));
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		correction = json(response).get("correctionId").asLong();
	}

	// Response

	/** AC-08 */
	@Test
	void reportsEveryCorrectionAsDone() throws Exception {
		Instant before = Instant.now().minusMillis(1);
		HttpResponse<String> response = simulate(2, "ALL_FIXED");
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		JsonNode answer = json(response);
		assertThat(answer.propertyNames()).containsExactly("reviewId", "status", "revision", "responseId", "version",
				"evidenceIds", "request", "evidence");
		assertThat(answer.get("status").asString()).isEqualTo("REVIEW_EVIDENCE");
		assertThat(answer.get("revision").asLong()).isEqualTo(3);
		assertThat(answer.get("version").asInt()).isEqualTo(1);
		assertThat(answer.at("/request/response/decision").asString()).isEqualTo("PENDING");
		assertThat(answer.at("/request/status").asString()).isEqualTo("OPEN");
		assertThat(answer.at("/request/history").size()).isEqualTo(1);
		assertThat(answer.at("/request/scenarios").isEmpty()).isTrue();
		JsonNode evidence = answer.get("evidence");
		assertThat(evidence.findValuesAsString("evidenceId"))
			.containsExactlyElementsOf(texts(answer.get("evidenceIds")));
		assertThat(evidence.findValuesAsString("controlCode")).containsExactly("USB", "MAIL", "LOCK");
		assertThat(evidence.findValuesAsString("observedValue")).containsExactly("BLOCKED", "BLOCKED", "5");
		assertThat(evidence.findValuesAsString("deviceRef")).containsOnly("PC-001");
		assertThat(evidence.findValuesAsString("tester")).allMatch(tester -> tester.contains("simulated"));
		assertThat(evidence.at("/0/result").asString()).contains("Write denied", "書き込み拒否");
		assertThat(evidence.at("/2/result").asString()).contains("300 seconds");
		assertThat(Instant.parse(evidence.at("/0/testedAt").asString())).isBetween(before, Instant.now());
		assertThat(evidence.at("/0/openedAt").isNull()).isTrue();
		// Neither the storage nor the names of its files are revealed.
		assertThat(response.body()).doesNotContain("blob", ".pdf", "http", "teststorage", "officer");

		assertThat(owner.queryForMap("""
				select e.officer_id = r.officer_id as same_officer, actor_type, outcome, detail
				from audit_event e join review r using (review_id) where action = 'RESPONSE_SIMULATED'"""))
			.containsEntry("same_officer", true)
			.containsEntry("actor_type", "SIMULATED_IT")
			.containsEntry("outcome", "SUCCESS")
			.containsEntry("detail", "Request " + correction + ", response version 1, scenario ALL_FIXED. "
					+ "Simulated reports: %s USB, %s MAIL, %s LOCK."
						.formatted(texts(answer.get("evidenceIds")).toArray()));

		// Nothing is accepted, assessed again or approved.
		for (String table : List.of("evidence_review", "approval")) {
			assertThat(count(table)).as(table).isZero();
		}
		assertThat(count("assessment")).isEqualTo(1);
		assertThat(owner.queryForList("select observed_value from setting order by setting_id", String.class))
			.containsExactlyElementsOf(CorrectionIT.CLIENT_B.values());

		// A05 shows the same.
		JsonNode detail = json(signedIn("test_officer").send("GET", "/api/v1/reviews/" + seed.review(), null));
		assertThat(detail.get("request")).isEqualTo(answer.get("request"));
		assertThat(detail.get("evidence")).isEqualTo(evidence);
	}

	@Test
	void storesOnePrivateReportForEachCorrection() throws Exception {
		assertThat(simulate(2, "ALL_FIXED").statusCode()).isEqualTo(201);
		Map<String, byte[]> files = files();
		List<Map<String, Object>> saved = owner
			.queryForList("select blob_key, item_id, observed_value from evidence order by evidence_id");
		assertThat(newFiles()).containsExactlyInAnyOrderElementsOf(
				saved.stream().map(row -> (String) row.get("blob_key")).toList());
		for (Map<String, Object> row : saved) {
			String key = (String) row.get("blob_key");
			assertThat(key).matches("reviews/%d/requests/%d/v1/item-%s-[0-9a-f-]{36}\\.pdf".formatted(seed.review(),
					correction, row.get("item_id")));
			try (PDDocument document = Loader.loadPDF(files.get(key))) {
				assertThat(new PDFTextStripper().getText(document)).contains("SIMULATED EVIDENCE", "PC-001",
						"Client B", "Section 4", "CA-" + correction + " v1");
			}
		}
	}

	/** The lock misses its limit by a minute. That is not judged here, but when the officer accepts it. */
	@Test
	void reportsAPartialCorrection() throws Exception {
		HttpResponse<String> response = simulate(2, "LOCK_6");
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		assertThat(json(response).get("evidence").findValuesAsString("observedValue")).containsExactly("BLOCKED",
				"BLOCKED", "6");
		assertThat(json(response).at("/evidence/2/result").asString()).contains("360 seconds");
		assertThat(json(response).get("status").asString()).isEqualTo("REVIEW_EVIDENCE");
	}

	@Test
	void takesTheValuesFromTheAgreement() throws Exception {
		createOfficer();
		seed = review("Client C", "PC-002");
		owner.update("update rule set target_value = '10' where control_code = 'LOCK'");
		owner.update("update rule set target_value = 'DISABLED' where control_code = 'FIREWALL'");
		long run = firstRun(seed, SchemaFixture.values("BLOCKED", "BLOCKED", "15", "ENABLED", "ENABLED"));
		owner.update("update finding set outcome = 'GAP' where setting_id = "
				+ "(select setting_id from setting join rule using (rule_id) where control_code = 'FIREWALL')");
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"1\"";
		correction = json(browser.send("POST", "/api/v1/reviews/" + seed.review() + "/corrections", """
				{"runId":%d,"ownerTeam":"IT","dueDate":"2099-01-05","instructions":"Fix all."}""".formatted(run)))
			.get("correctionId")
			.asLong();
		JsonNode answer = json(simulate(2, "LOCK_6"));
		assertThat(answer.get("evidence").findValuesAsString("observedValue")).containsExactly("11", "DISABLED");
		assertThat(answer.get("evidence").findValuesAsString("deviceRef")).containsOnly("PC-002");
	}

	/** ST-09. Returning a response belongs to S07, so the test does it in the database. */
	@Test
	void keepsReturnedResponsesAndAddsANewVersion() throws Exception {
		JsonNode first = json(simulate(2, "LOCK_6"));
		Map<String, byte[]> firstFiles = files();
		long evidence = first.at("/evidenceIds/0").asLong();
		SchemaFixture.markReviewed(owner, seed, evidence);
		owner.update("update response set decision = 'RETURNED', return_reason = 'Lock is too long'");
		owner.update("update review set status = 'IN_PROGRESS', revision = 4");

		JsonNode second = json(simulate(4, "ALL_FIXED"));
		assertThat(second.get("version").asInt()).isEqualTo(2);
		assertThat(second.get("revision").asLong()).isEqualTo(5);
		assertThat(second.at("/request/history").findValuesAsString("version")).containsExactly("2", "1");
		assertThat(second.at("/request/history/1/returnReason").asString()).isEqualTo("Lock is too long");
		assertThat(texts(second.get("evidenceIds"))).doesNotContainAnyElementsOf(texts(first.get("evidenceIds")));
		assertThat(second.get("evidence")).allMatch(report -> report.get("reviewedAt").isNull());
		// The first version, its marks and its files are unchanged.
		assertThat(count("evidence")).isEqualTo(6);
		assertThat(owner.queryForList("select evidence_id from evidence_review", Long.class)).containsExactly(evidence);
		assertThat(files()).containsAllEntriesOf(firstFiles).hasSize(firstFiles.size() + 3);
	}

	// Evidence checks

	/** The database would accept a report of another device, so the service has to refuse it. */
	@Test
	void rejectsEvidenceOfAnotherDevice() throws Exception {
		alter(report -> report.control().name().equals("MAIL") ? with(report, report.itemId(), "PC-999", null) : report);
		assertEvidenceRejected();
	}

	@Test
	void rejectsEvidenceThatAnswersAnotherCorrection() throws Exception {
		alter(report -> with(report, report.itemId() + 1000, "PC-001", null));
		assertEvidenceRejected();
	}

	@Test
	void rejectsImpossibleValues() throws Exception {
		alter(report -> with(report, report.itemId(), "PC-001", "MAYBE"));
		assertEvidenceRejected();
	}

	@Test
	void rejectsAnIncompleteResponse() throws Exception {
		doReturn(List.of()).when(it).test(any(), any(), any(), any());
		assertEvidenceRejected();
	}

	/** Only one report may name the other device, and only the one the scenario is known for. */
	@ParameterizedTest
	@ValueSource(strings = { "PC-998", "PC-999" })
	void limitsTheWrongDeviceScenario(String device) throws Exception {
		alter(report -> with(report, report.itemId(), device, null));
		assertUnchanged(() -> assertError(simulate(2, "WRONG_DEVICE"), 409, "EVIDENCE", "M07"));
		reset(it);
		JsonNode answer = json(simulate(2, "WRONG_DEVICE"));
		assertThat(answer.get("evidence").findValuesAsString("deviceRef")).containsExactly("PC-999", "PC-001",
				"PC-001");
		assertThat(answer.get("status").asString()).isEqualTo("REVIEW_EVIDENCE");
	}

	// Rejected input, access, revision and status

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "all_fixed", "NO_REPORT" })
	void rejectsUnknownScenarios(String scenario) throws Exception {
		assertUnchanged(() -> {
			HttpResponse<String> response = simulate(2, scenario);
			assertError(response, 422, "REQUEST", "M06");
			assertThat(json(response).get("fields").toString()).isEqualTo("[\"scenario\"]");
		});
	}

	@Test
	void offersThePartialCorrectionOnlyForTheScreenLock() throws Exception {
		createOfficer();
		open(SchemaFixture.USB_GAP);
		JsonNode detail = json(signedIn("test_officer").send("GET", "/api/v1/reviews/" + seed.review(), null));
		assertThat(detail.at("/request/scenarios").toString()).isEqualTo("[\"ALL_FIXED\",\"WRONG_DEVICE\"]");
		assertUnchanged(() -> assertError(simulate(2, "LOCK_6"), 422, "REQUEST", "M06"));
	}

	@Test
	void refusesRequestsWithoutSessionTokenOrOwnership() throws Exception {
		String body = "{\"scenario\":\"ALL_FIXED\"}";
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"2\"";
		assertUnchanged(() -> {
			Browser stranger = anonymous();
			stranger.open();
			stranger.ifMatch = "\"2\"";
			assertError(stranger.send("POST", path(correction), body), 401, "AUTH", "M01");
			String token = browser.csrfToken;
			browser.csrfToken = null;
			assertError(browser.send("POST", path(correction), body), 403, "DENIED", "M02");
			browser.csrfToken = token;
			assertError(browser.send("POST", path(correction + 1000), body), 404, "MISSING", "M03");
			assertError(browser.send("POST", path("abc"), body), 404, "MISSING", "M03");
			assertError(browser.send("POST", path(correction), "{"), 422, "REQUEST", "M06");
		});
		transferToAnotherOfficer(seed);
		assertUnchanged(() -> assertError(browser.send("POST", path(correction), body), 404, "MISSING", "M03"));
	}

	@Test
	void isUnavailableWithoutTheDemoFlag() throws Exception {
		doReturn(false).when(it).isEnabled();
		assertUnchanged(() -> assertError(simulate(2, "ALL_FIXED"), 403, "DENIED", "M02"));
		assertThat(new SimulatedIt(false).scenarios(List.of())).isEmpty();
	}

	@Test
	void requiresTheCurrentRevision() throws Exception {
		assertUnchanged(() -> assertError(simulate(1, "ALL_FIXED"), 409, "STALE", "M09"));
		assertThat(simulate(2, "ALL_FIXED").statusCode()).isEqualTo(201);
		filesBefore = Set.copyOf(files().keySet());
		assertUnchanged(() -> {
			assertError(simulate(2, "ALL_FIXED"), 409, "STALE", "M09");
			assertError(simulate(3, "ALL_FIXED"), 409, "STATE", "M08");
		});
	}

	@ParameterizedTest
	@CsvSource({ "GAPS_FOUND,OPEN", "REVIEW_EVIDENCE,OPEN", "READY_FOR_APPROVAL,CLOSED", "APPROVED,CLOSED",
			"IN_PROGRESS,CLOSED" })
	void requiresAnOpenRequestInProgress(String status, String request) throws Exception {
		owner.update("update review set status = ?", status);
		owner.update("update correction set status = ?", request);
		assertUnchanged(() -> assertError(simulate(2, "ALL_FIXED"), 409, "STATE", "M08"));
	}

	// Concurrency, rollback and storage failures

	@Test
	void acceptsOneOfSeveralSimultaneousResponses() throws Exception {
		List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			Browser browser = signedIn("test_officer");
			browser.ifMatch = "\"2\"";
			calls.add(() -> browser.send("POST", path(correction), "{\"scenario\":\"ALL_FIXED\"}"));
		}
		List<HttpResponse<String>> responses = whileLocked(
				"select 1 from review where review_id = " + seed.review() + " for update", calls);
		assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409, 409, 409);
		assertThat(owner.queryForObject("select revision from review", Long.class)).isEqualTo(3);
		assertThat(count("response")).isEqualTo(1);
		assertThat(count("evidence")).isEqualTo(3);
		// The files of the refused requests are gone, those of the saved one are not.
		assertThat(newFiles()).containsExactlyInAnyOrderElementsOf(
				owner.queryForList("select blob_key from evidence", String.class));
	}

	@ParameterizedTest
	@CsvSource({ "evidence,observed_value <> '5'", "audit_event,action <> 'RESPONSE_SIMULATED'",
			"review,status <> 'REVIEW_EVIDENCE'" })
	void savesNothingIfOnePartFails(String table, String condition) throws Exception {
		owner.execute("alter table " + table + " add constraint test_failure check (" + condition + ")");
		try {
			assertUnchanged(() -> {
				HttpResponse<String> response = simulate(2, "ALL_FIXED");
				assertError(response, 500, "SAVE", "M11");
				assertThat(response.body()).doesNotContain("test_failure", table, "constraint", ".pdf");
			});
		}
		finally {
			owner.execute("alter table " + table + " drop constraint test_failure");
		}
		assertThat(simulate(2, "ALL_FIXED").statusCode()).isEqualTo(201);
	}

	@Test
	void recoversFromAStorageFailure() throws Exception {
		// The second file fails. The storage is still down when the first one should be removed.
		List<String> stored = new ArrayList<>();
		doAnswer(call -> {
			if (stored.size() == 1) {
				throw new StorageUnavailableException("Test failure at http://storage.example", null);
			}
			stored.add(call.getArgument(0));
			return call.callRealMethod();
		}).when(storage).store(any(), any());
		doThrow(new StorageUnavailableException("Test failure", null)).when(storage).delete(any());
		Map<String, Object> before = contents();
		HttpResponse<String> response = simulate(2, "ALL_FIXED");
		assertError(response, 503, "STORAGE", "M10");
		assertThat(response.body()).doesNotContain("http", ".pdf", "Test failure");
		assertThat(contents()).isEqualTo(before);
		cleanup.run();
		assertThat(newFiles()).containsExactlyElementsOf(stored).hasSize(1);

		reset(storage);
		cleanup.run();
		assertThat(newFiles()).isEmpty();
		assertThat(simulate(2, "ALL_FIXED").statusCode()).isEqualTo(201);
		cleanup.run();
		assertThat(newFiles()).hasSize(3);
	}

	/** A commit can succeed although its confirmation gets lost. Its files must survive. */
	@Test
	void neverRemovesTheFileOfASavedReport() throws Exception {
		assertThat(simulate(2, "ALL_FIXED").statusCode()).isEqualTo(201);
		List<String> saved = owner.queryForList("select blob_key from evidence", String.class);
		storage.store("reviews/0/unused.pdf", new byte[] { 1 });
		List<String> all = new ArrayList<>(saved);
		all.add("reviews/0/unused.pdf");
		var discard = EvidenceCleanup.class.getDeclaredMethod("discard", java.util.Collection.class);
		discard.setAccessible(true);
		discard.invoke(cleanup, all);
		cleanup.run();
		assertThat(newFiles()).containsExactlyInAnyOrderElementsOf(saved);
	}

	// Helpers

	private interface Call {

		void run() throws Exception;

	}

	/** Neither a row nor a file may change. */
	private void assertUnchanged(Call call) throws Exception {
		Map<String, Object> before = contents();
		call.run();
		assertThat(contents()).isEqualTo(before);
		assertThat(newFiles()).isEmpty();
	}

	private void assertEvidenceRejected() throws Exception {
		assertUnchanged(() -> {
			HttpResponse<String> response = simulate(2, "ALL_FIXED");
			assertError(response, 409, "EVIDENCE", "M07");
			assertThat(response.body()).doesNotContain("PC-999");
		});
		reset(it);
		assertThat(simulate(2, "ALL_FIXED").statusCode()).isEqualTo(201);
	}

	@SuppressWarnings("unchecked")
	private void alter(UnaryOperator<TestReport> change) {
		doAnswer(call -> ((List<TestReport>) call.callRealMethod()).stream().map(change).toList()).when(it)
			.test(any(), any(), any(), any());
	}

	private static TestReport with(TestReport report, long item, String device, String value) {
		return new TestReport(item, report.control(), device, report.tester(), report.testedAt(), report.source(),
				report.procedure(), value == null ? report.observedValue() : value, report.result());
	}

	private Set<String> newFiles() {
		Set<String> files = new TreeSet<>(files().keySet());
		files.removeAll(filesBefore);
		return files;
	}

	private static String path(Object id) {
		return "/api/v1/corrections/" + id + "/simulate";
	}

	private HttpResponse<String> simulate(long revision, String scenario) throws Exception {
		Browser browser = signedIn("test_officer");
		browser.ifMatch = "\"" + revision + "\"";
		return browser.send("POST", path(correction),
				JsonMapper.shared().createObjectNode().put("scenario", scenario).toString());
	}

	private static List<String> texts(JsonNode array) {
		List<String> texts = new ArrayList<>();
		for (JsonNode entry : array) {
			texts.add(entry.asString());
		}
		return texts;
	}

	private int count(String table) {
		return owner.queryForObject("select count(*) from " + table, Integer.class);
	}

}
