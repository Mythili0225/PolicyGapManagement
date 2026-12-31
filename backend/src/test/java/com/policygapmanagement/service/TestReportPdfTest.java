package com.policygapmanagement.service;

import java.time.Instant;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import com.policygapmanagement.common.ComparisonOperator;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.SimulationScenario;
import com.policygapmanagement.service.SimulatedIt.Requested;

import static org.assertj.core.api.Assertions.assertThat;

class TestReportPdfTest {

	private static final Instant TESTED = Instant.parse("2026-12-30T15:04:05Z");

	private final TestReportPdf pdf = new TestReportPdf();

	private final SimulatedIt it = new SimulatedIt(true);

	/** BR-08 and the evidence viewer of the Detailed Design. */
	@Test
	void showsTheWholeTestInBothLanguages() throws Exception {
		String text = text("Client B", report(ControlCode.LOCK, "5", SimulationScenario.LOCK_6));
		assertThat(text).contains("SIMULATED EVIDENCE", "架空の証跡", "CA-80 v1 LOCK", "Client B", "銀行システム", "CNT-002 v1 §4.3",
				"PC-001", "Ren Suzuki (simulated)", "鈴木 蓮", "2026/12/31 00:04:05 JST", "15 min / 15分", "≤ 5 min / 5分",
				"6 min / 6分", "Inactivity timer test", "画面ロック動作テスト", "timed the automatic lock", "360 seconds",
				"does not verify any real device");
	}

	@Test
	void fitsLongNamesAndUnknownCharactersOnOnePage() throws Exception {
		assertThat(text("長い顧客名".repeat(8), report(ControlCode.MAIL, "BLOCKED", SimulationScenario.ALL_FIXED)))
			.contains("Zero bytes transferred");
		assertThat(text("\uD83D\uDE00 \u0E01 Client", report(ControlCode.USB, "BLOCKED", SimulationScenario.ALL_FIXED)))
			.contains("? ? Client");
	}

	/** A client can require anything the agreement form allows. */
	@Test
	void describesEveryPossibleTarget() throws Exception {
		assertThat(result(ControlCode.USB, "BLOCKED")).startsWith("Write denied");
		assertThat(result(ControlCode.USB, "ALLOWED")).startsWith("Write succeeded");
		assertThat(result(ControlCode.MAIL, "BLOCKED")).startsWith("Attachment blocked");
		assertThat(result(ControlCode.MAIL, "ALLOWED")).contains("accepted");
		assertThat(result(ControlCode.LOCK, "5")).contains("300 seconds");
		assertThat(result(ControlCode.DISK, "ENABLED")).contains("on");
		assertThat(result(ControlCode.DISK, "DISABLED")).contains("off");
		assertThat(result(ControlCode.FIREWALL, "ENABLED")).contains("on");
		assertThat(result(ControlCode.FIREWALL, "DISABLED")).contains("off");
	}

	private String result(ControlCode control, String target) {
		return report(control, target, SimulationScenario.ALL_FIXED).result().en();
	}

	private TestReport report(ControlCode control, String target, SimulationScenario scenario) {
		return it.test(scenario, "PC-001", List.of(new Requested(1, control, target)), TESTED).getFirst();
	}

	private String text(String client, TestReport report) throws Exception {
		boolean lock = report.control() == ControlCode.LOCK;
		byte[] file = pdf.write(new TestReportPdf.Subject("CA-80 v1 " + report.control(), client,
				new LocalizedName("Banking System", "銀行システム開発"), "CNT-002 v1", "§4.3", lock ? "15" : "ALLOWED",
				lock ? ComparisonOperator.LTE : ComparisonOperator.EQ, lock ? "5" : "BLOCKED"), report);
		assertThat(file.length).isLessThan(100_000);
		try (PDDocument document = Loader.loadPDF(file)) {
			assertThat(document.getNumberOfPages()).isEqualTo(1);
			return new PDFTextStripper().getText(document);
		}
	}

}
