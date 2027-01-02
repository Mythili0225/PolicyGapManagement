package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.policygapmanagement.Browser;
import com.policygapmanagement.sampledata.SampleDataRegistration;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.assertError;
import static org.assertj.core.api.Assertions.assertThat;

/** Exports the reports of approved reviews (A15) over HTTP. */
class ReportIT extends ReviewApiTestSupport {

	private static final List<String> CONTROLS = List.of("USB", "MAIL", "LOCK", "DISK", "FIREWALL");

	private Browser browser;

	private Seed seed;

	private OfficerActions actions;

	/** Client B after a returned response, a partial correction and a second request. */
	private void approvedAfterTwoRounds() throws Exception {
		seed = review("Client B", "PC-001");
		owner.update("""
				update officer set officer_name = 'Test Officer', officer_name_ja = '試験 担当' where officer_id = ?""",
				officer);
		owner.update("""
				update assignment set employee_name_ja = '髙橋 アルジュン', project_name = 'Banking',
				    project_name_ja = '銀行①', end_date = '2027-12-31'""");
		firstRun(seed, CorrectionIT.CLIENT_B);
		browser = signedIn("test_officer");
		actions = new OfficerActions(browser, owner, seed.review());
		long first = actions.request("Fix all.\n至急お願いします。");
		actions.returnToIt(actions.respond(first, "WRONG_DEVICE"), "別の端末です。");
		actions.accept(actions.respond(first, "LOCK_6"));
		actions.accept(actions.respond(actions.request("=cmd|' /C calc'!A0"), "ALL_FIXED"));
		assertThat(actions.approve().statusCode()).isEqualTo(201);
	}

	// CSV

	/** AC-13, AC-15, BR-10 */
	@Test
	void exportsTheApprovedRecordAsCsv() throws Exception {
		approvedAfterTwoRounds();
		HttpResponse<byte[]> response = download("csv", "ja");
		assertThat(response.headers().firstValue("Content-Type").orElseThrow()).isEqualToIgnoringCase(
				"text/csv;charset=UTF-8");
		assertThat(response.headers().firstValue("Content-Disposition"))
			.hasValue("attachment; filename=\"compliance-report-" + seed.review() + "-ja.csv\"");
		assertPrivate(response);
		// Excel needs the mark at the very start to read UTF-8.
		assertThat(response.body()).startsWith(0xEF, 0xBB, 0xBF);
		String csv = new String(response.body(), StandardCharsets.UTF_8).substring(1);
		assertThat(csv).endsWith("\"\r\n").doesNotContain("\uFFFD");
		List<List<String>> table = parse(csv);
		assertThat(table).hasSize(6).allSatisfy(row -> assertThat(row).hasSameSizeAs(table.getFirst()));
		assertThat(table.getFirst()).doesNotHaveDuplicates();

		List<Map<String, String>> rows = rows(table);
		assertThat(rows).extracting(row -> row.get("項目コード")).isEqualTo(CONTROLS);
		assertThat(rows).allSatisfy(row -> assertThat(row).containsEntry("レポート番号", "REV-" + seed.review())
			.containsEntry("承認状況", "承認済み")
			.containsEntry("顧客", "Client B")
			.containsEntry("プロジェクトID", "PRJ")
			.containsEntry("プロジェクト名", "銀行①")
			.containsEntry("社員名", "髙橋 アルジュン")
			.containsEntry("端末ID", "PC-001")
			.containsEntry("配属開始日", "2027/01/01")
			.containsEntry("配属終了日", "2027/12/31")
			.containsEntry("契約書バージョン", String.valueOf(seed.policy()))
			.containsEntry("適用開始日", "2026/12/01")
			.containsEntry("要件の確定日時", time("select confirmed_at from review"))
			.containsEntry("初回評価", "5項目中2項目が適合")
			.containsEntry("最終評価", "5項目中5項目が適合")
			.containsEntry("承認対象の評価", "RUN-" + actions.latestRun())
			.containsEntry("最終判定", "適合（5項目すべて）")
			.containsEntry("承認者", "試験 担当")
			.containsEntry("承認日時", time("select approved_at from approval"))
			.containsEntry("最終の判定", "適合")
			.containsEntry("初回設定値の情報源", "Test inventory"));
		assertThat(rows).allSatisfy(row -> assertThat(row.get("データの種別")).contains("架空", "シミュレーション"));
		assertThat(rows).allSatisfy(row -> assertThat(row.get("作成日時")).matches("\\d{4}/\\d\\d/\\d\\d \\d\\d:\\d\\d:\\d\\d JST"));

		Map<String, String> lock = rows.get(2);
		List<Long> requests = owner.queryForList("select correction_id from correction order by 1", Long.class);
		assertThat(lock).containsEntry("セキュリティ項目", "画面ロック")
			.containsEntry("判定条件", "以下")
			.containsEntry("要求値", "5")
			.containsEntry("単位", "分")
			.containsEntry("初回の設定値", "15")
			.containsEntry("初回の判定", "ギャップ")
			.containsEntry("最終の確認値", "5")
			// The report of the second request proves the final value.
			.containsEntry("証跡ID（架空）", "EV-" + owner.queryForObject("select max(evidence_id) from evidence", Long.class))
			.containsEntry("回答の版", "1")
			.containsEntry("是正依頼", "CA-" + requests.get(0) + ": 完了\nCA-" + requests.get(1) + ": 完了")
			.containsEntry("対応期限", "CA-" + requests.get(0) + ": 2099/01/05\nCA-" + requests.get(1) + ": 2099/01/05")
			.containsEntry("依頼内容",
					"CA-" + requests.get(0) + ": Fix all.\n至急お願いします。\nCA-" + requests.get(1) + ": =cmd|' /C calc'!A0")
			.containsEntry("回答の確認結果",
					"CA-" + requests.get(0) + ": 第1版 差し戻し済み, 第2版 承認済み\nCA-" + requests.get(1) + ": 第1版 承認済み")
			.containsEntry("差し戻し理由", "CA-" + requests.get(0) + ": 第1版: 別の端末です。");
		assertThat(rows.get(0)).containsEntry("回答の版", "2")
			.containsEntry("初回の設定値", "許可")
			.containsEntry("最終の確認値", "禁止")
			.containsEntry("単位", "");
		assertThat(rows.get(3)).containsEntry("証跡ID（架空）", "不要")
			.containsEntry("初回の判定", "適合")
			.containsEntry("是正依頼", "なし");
	}

	@Test
	void exportsTheSameRecordInEnglish() throws Exception {
		approvedAfterTwoRounds();
		List<Map<String, String>> rows = rows(parse(text("csv", "en").substring(1)));
		assertThat(rows.get(2)).containsEntry("Project name", "Banking")
			.containsEntry("Approving officer", "Test Officer")
			.containsEntry("Initial assessment", "2 of 5 passed")
			.containsEntry("Comparison", "At most")
			.containsEntry("Initial value", "15")
			.containsEntry("Unit", "min")
			.containsEntry("Verified value", "5")
			.containsEntry("Final result", "Pass");
		assertThat(rows.get(4)).containsEntry("Evidence ID (simulated)", "Not required");
	}

	@Test
	void neutralizesFormulas() throws Exception {
		seed = review("Client A", "PC-002");
		owner.update("update assignment set employee_name = ?, project_name = ?, employee_ref = ?, device_ref = ?",
				"=HYPERLINK(\"http://x\",\"a\")", " \t+1", "@SUM(1)", "-2");
		owner.update("update rule set clause = '＝1+1' where control_code = 'USB'");
		approve(seed);
		browser = signedIn("test_officer");
		String csv = text("csv", "en");
		Map<String, String> row = rows(parse(csv.substring(1))).getFirst();
		assertThat(row).containsEntry("Employee name", "'=HYPERLINK(\"http://x\",\"a\")")
			.containsEntry("Project name", "' \t+1")
			.containsEntry("Employee ID", "'@SUM(1)")
			.containsEntry("Device ID", "'-2")
			.containsEntry("Clause", "'＝1+1");
		for (List<String> cells : parse(csv.substring(1))) {
			assertThat(cells).noneMatch(cell -> cell.strip().matches("(?s)[=+\\-@].*"));
		}
	}

	// Print

	@Test
	void printsTheWholeReview() throws Exception {
		approvedAfterTwoRounds();
		HttpResponse<byte[]> response = download("print", "ja");
		assertThat(response.headers().firstValue("Content-Type").orElseThrow()).isEqualToIgnoringCase(
				"text/html;charset=UTF-8");
		assertThat(response.headers().firstValue("Content-Disposition"))
			.hasValue("inline; filename=\"compliance-report-" + seed.review() + "-ja.html\"");
		assertPrivate(response);
		String html = new String(response.body(), StandardCharsets.UTF_8);
		assertThat(html).startsWith("<!DOCTYPE html>").contains("<html lang=\"ja\">", "<meta charset=\"UTF-8\">");
		String words = words(html);
		assertThat(words).contains("端末適合性確認書（デモ）", "REV-" + seed.review(), "承認状況: 承認済み", "架空のデモデータ",
				"実際の端末の検査、テスト、変更を行っていません", "銀行①", "髙橋 アルジュン", "PC-001", "2027/12/31", "Section 4",
				"5項目中2項目が適合", "5項目中5項目が適合", "15 分", "5 分以下", "至急お願いします。", "第1版: 差し戻し済み", "別の端末です。",
				"PC-999", "第2版: 承認済み", "6 分", "試験 担当", time("select approved_at from approval"),
				"RUN-" + actions.latestRun());
		for (long report : owner.queryForList("select evidence_id from evidence", Long.class)) {
			assertThat(words).contains("EV-" + report);
		}
		assertThat(html.split("<tr", -1)).hasSizeGreaterThan(15);
		// Rows stay whole, and the header is repeated on every page.
		assertThat(html).contains("@page { size: A4", "break-inside: avoid", "display: table-header-group");
		assertThat(words(text("print", "en"))).contains("Device compliance report (demo)", "Approval status: Approved",
				"did not scan, test or change any laptop", "Banking", "Test Officer", "At most 5 min",
				"Simulated IT response, version 1: Returned");
	}

	@Test
	void saysThatNoCorrectionWasNeeded() throws Exception {
		new SampleDataRegistration(owner.getDataSource()).register(PASSWORD);
		seed = new Seed("", 0, 0, 0, Map.of(), owner.queryForObject("select review_id from approval", Long.class));
		browser = signedIn("officer_demo");
		assertThat(words(text("print", "ja"))).contains("初回評価でギャップがなかったため、是正依頼はありません。", "佐藤 美咲",
				"2026/11/17 10:30:00 JST", "10 分以下", "ERPシステム開発", "不要", "未設定");
		assertThat(rows(parse(text("csv", "ja").substring(1)))).allSatisfy(row -> assertThat(row)
			.containsEntry("証跡ID（架空）", "不要")
			.containsEntry("是正依頼", "なし")
			.containsEntry("初回評価", "5項目中5項目が適合"));
	}

	@Test
	void escapesHtml() throws Exception {
		seed = review("Client B", "PC-001");
		String script = "<script>alert(1)</script>";
		String image = "\"><img src=x onerror='alert(1)'>&amp;";
		owner.update("update assignment set employee_name = ?, project_name = ?", script, image);
		owner.update("update rule set clause = ?", script);
		firstRun(seed, CorrectionIT.CLIENT_B);
		browser = signedIn("test_officer");
		actions = new OfficerActions(browser, owner, seed.review());
		long request = actions.request("</p>" + script);
		actions.returnToIt(actions.respond(request, "ALL_FIXED"), "</style>" + image);
		actions.accept(actions.respond(request, "ALL_FIXED"));
		assertThat(actions.approve().statusCode()).isEqualTo(201);
		String html = text("print", "en");
		assertThat(html).doesNotContain("<script", "<img", "</p><", "</style>\"")
			.contains("&lt;script&gt;alert(1)&lt;/script&gt;",
					"&quot;&gt;&lt;img src=x onerror=&#39;alert(1)&#39;&gt;&amp;amp;",
					"default-src 'none'; style-src 'unsafe-inline'");
	}

	// Access, options and history

	@Test
	void refusesReportsBeforeTheApproval() throws Exception {
		seed = review("Client A", "PC-002");
		browser = signedIn("test_officer");
		firstRun(seed, SchemaFixture.COMPLIANT);
		for (String status : List.of("GAPS_FOUND", "IN_PROGRESS", "REVIEW_EVIDENCE", "READY_FOR_APPROVAL")) {
			owner.update("update review set status = ?", status);
			Map<String, Object> before = contents();
			assertError(browser.send("GET", path("csv", "en"), null), 409, "STATE", "M08");
			assertError(browser.send("GET", path("print", "ja"), null), 409, "STATE", "M08");
			assertThat(contents()).isEqualTo(before);
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "?format=csv", "?lang=en", "?format=pdf&lang=en", "?format=CSV&lang=en",
			"?format=csv&lang=fr", "?format=csv&lang=../en", "?format=csv&format=print&lang=en" })
	void refusesUnknownOptions(String query) throws Exception {
		seed = review("Client A", "PC-002");
		approve(seed);
		browser = signedIn("test_officer");
		Map<String, Object> before = contents();
		assertError(browser.send("GET", "/api/v1/reviews/" + seed.review() + "/report" + query, null), 422, "REQUEST",
				"M06");
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void showsReportsOnlyToTheOfficerOfTheReview() throws Exception {
		seed = review("Client A", "PC-002");
		approve(seed);
		browser = signedIn("test_officer");
		Map<String, Object> before = contents();
		assertError(anonymous().send("GET", path("csv", "en"), null), 401, "AUTH", "M01");
		assertError(browser.send("GET", "/api/v1/reviews/999999/report?format=csv&lang=en", null), 404, "MISSING",
				"M03");
		assertThat(contents()).isEqualTo(before);
		transferToAnotherOfficer(seed);
		assertError(browser.send("GET", path("print", "en"), null), 404, "MISSING", "M03");
		owner.update("update officer set active = false");
		assertError(browser.send("GET", path("print", "en"), null), 401, "AUTH", "M01");
		assertThat(exports()).isEmpty();
	}

	/** Each generated report is one event. Nothing else changes, not even the revision. */
	@Test
	void recordsEveryExport() throws Exception {
		approvedAfterTwoRounds();
		Map<String, Object> before = contents();
		text("csv", "ja");
		text("print", "en");
		assertThat(exports()).containsExactly("OFFICER " + officer + " SUCCESS Run 3. Format csv, language ja.",
				"OFFICER " + officer + " SUCCESS Run 3. Format print, language en.");
		Map<String, Object> after = contents();
		before.remove("audit_event");
		after.remove("audit_event");
		assertThat(after).isEqualTo(before);
	}

	@Test
	void deliversNoReportWithoutItsAuditEvent() throws Exception {
		seed = review("Client A", "PC-002");
		approve(seed);
		browser = signedIn("test_officer");
		owner.execute("alter table audit_event add constraint test_failure check (action <> 'REPORT_EXPORTED')");
		try {
			assertError(browser.send("GET", path("csv", "en"), null), 500, "SAVE", "M11");
		}
		finally {
			owner.execute("alter table audit_event drop constraint test_failure");
		}
		assertThat(exports()).isEmpty();
	}

	/** AC-17 */
	@Test
	void containsNothingConfidential() throws Exception {
		approvedAfterTwoRounds();
		List<String> secrets = new ArrayList<>(owner.queryForList("select blob_key from evidence", String.class));
		secrets.addAll(owner.queryForList("select password_hash from officer", String.class));
		secrets.addAll(List.of("test_officer", "bcrypt", "blob", "http:", browser.csrfToken, browser.sessionId));
		for (String format : List.of("csv", "print")) {
			for (String language : List.of("en", "ja")) {
				assertThat(text(format, language)).doesNotContain(secrets);
			}
		}
	}

	/** The report of one review never shows records of another. */
	@Test
	void keepsReviewsApart() throws Exception {
		Seed other = review("Client Z", "PC-ZZZ");
		approve(other);
		approvedNextToAnother();
		assertThat(text("print", "en")).doesNotContain("Client Z", "PC-ZZZ");
		seed = other;
		assertThat(text("csv", "en")).doesNotContain("Client B", "PC-001", "\"EV-", "CA-");
	}

	private void approvedNextToAnother() throws Exception {
		seed = review("Client B", "PC-001");
		firstRun(seed, CorrectionIT.CLIENT_B);
		browser = signedIn("test_officer");
		actions = new OfficerActions(browser, owner, seed.review());
		actions.correctEverything();
		assertThat(actions.approve().statusCode()).isEqualTo(201);
	}

	// Helpers

	private static void assertPrivate(HttpResponse<?> response) {
		assertThat(response.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store", "private");
		assertThat(response.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
		assertThat(response.headers().firstValue("Content-Security-Policy").orElseThrow()).contains(
				"default-src 'none'", "frame-ancestors 'none'");
	}

	private String path(String format, String language) {
		return "/api/v1/reviews/" + seed.review() + "/report?format=" + format + "&lang=" + language;
	}

	private HttpResponse<byte[]> download(String format, String language) throws Exception {
		HttpResponse<byte[]> response = browser.send("GET", path(format, language), null, BodyHandlers.ofByteArray());
		assertThat(response.statusCode()).as(new String(response.body(), StandardCharsets.UTF_8)).isEqualTo(200);
		return response;
	}

	private String text(String format, String language) throws Exception {
		return new String(download(format, language).body(), StandardCharsets.UTF_8);
	}

	/** What a reader sees. */
	private static String words(String html) {
		return html.replaceAll("(?s)<style>.*?</style>", "")
			.replaceAll("<[^>]+>", " ")
			.replaceAll("[ \\n]+", " ")
			.replace(" : ", ": ");
	}

	private String time(String sql) {
		return owner.queryForObject("select to_char((" + sql
				+ " limit 1) at time zone 'Asia/Tokyo', 'YYYY/MM/DD HH24:MI:SS \"JST\"')", String.class);
	}

	private List<String> exports() {
		return owner.queryForList("""
				select actor_type || ' ' || officer_id || ' ' || outcome || ' ' || detail from audit_event
				where action = 'REPORT_EXPORTED' order by event_id""", String.class);
	}

	private static List<Map<String, String>> rows(List<List<String>> table) {
		return table.stream().skip(1).map(cells -> {
			Map<String, String> row = new LinkedHashMap<>();
			for (int i = 0; i < cells.size(); i++) {
				row.put(table.getFirst().get(i), cells.get(i));
			}
			return row;
		}).toList();
	}

	/** Reads quoted CSV as RFC 4180 describes it, and fails on anything that is not quoted. */
	private static List<List<String>> parse(String csv) {
		List<List<String>> table = new ArrayList<>();
		List<String> row = new ArrayList<>();
		int i = 0;
		while (i < csv.length()) {
			assertThat(csv.charAt(i)).isEqualTo('"');
			StringBuilder cell = new StringBuilder();
			for (i++; csv.charAt(i) != '"' || i + 1 < csv.length() && csv.charAt(i + 1) == '"'; i++) {
				cell.append(csv.charAt(i));
				if (csv.charAt(i) == '"') {
					i++;
				}
			}
			row.add(cell.toString());
			i++;
			if (csv.charAt(i) == ',') {
				i++;
			}
			else {
				assertThat(csv.substring(i, i + 2)).isEqualTo("\r\n");
				i += 2;
				table.add(row);
				row = new ArrayList<>();
			}
		}
		return table;
	}

}
