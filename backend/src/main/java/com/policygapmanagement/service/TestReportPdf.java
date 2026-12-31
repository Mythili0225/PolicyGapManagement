package com.policygapmanagement.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.policygapmanagement.common.ComparisonOperator;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.LocalizedName;

/** Writes a simulated test report as a one-page PDF in English and Japanese. */
@Component
class TestReportPdf {

	private static final DateTimeFormatter JST = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss 'JST'")
		.withZone(ZoneId.of("Asia/Tokyo"));

	private static final Color TEXT = new Color(0x16, 0x2F, 0x40);

	private static final Color MUTED = new Color(0x51, 0x67, 0x74);

	private static final Color WARNING = new Color(0x8A, 0x4B, 0x00);

	private static final Color LINE = new Color(0xD5, 0xE1, 0xE2);

	private static final float LEFT = 56;

	private static final float VALUES = 210;

	private static final float RIGHT = PDRectangle.A4.getWidth() - 56;

	/**
	 * What the report is about, besides the test itself.
	 *
	 * @param reference names the request, response version and control. The evidence ID does not exist yet.
	 */
	record Subject(String reference, String clientRef, LocalizedName project, String agreement, String clause,
			String previousValue, ComparisonOperator operator, String requiredValue) {
	}

	byte[] write(Subject subject, TestReport report) {
		try (PDDocument document = new PDDocument();
				InputStream file = new ClassPathResource("fonts/BIZUDPGothic-Regular.ttf").getInputStream();
				ByteArrayOutputStream result = new ByteArrayOutputStream()) {
			document.getDocumentInformation().setTitle("SIMULATED EVIDENCE " + subject.reference());
			PDPage page = new PDPage(PDRectangle.A4);
			document.addPage(page);
			// Only the characters used are embedded.
			PDFont font = PDType0Font.load(document, file);
			try (PDPageContentStream content = new PDPageContentStream(document, page)) {
				new Layout(font, content).write(subject, report);
			}
			document.save(result);
			return result.toByteArray();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static String both(LocalizedName text) {
		return text.en() + "\n" + text.ja();
	}

	private static String value(ControlCode control, String value) {
		if (control == ControlCode.LOCK) {
			return value + " min / " + value + "分";
		}
		return switch (value) {
			case "ALLOWED" -> "Allowed / 許可";
			case "BLOCKED" -> "Blocked / 禁止";
			case "ENABLED" -> "Enabled / 有効";
			case "DISABLED" -> "Disabled / 無効";
			default -> value;
		};
	}

	private static final class Layout {

		private final PDFont font;

		private final PDPageContentStream content;

		private float y = PDRectangle.A4.getHeight() - 64;

		Layout(PDFont font, PDPageContentStream content) {
			this.font = font;
			this.content = content;
		}

		void write(Subject subject, TestReport report) throws IOException {
			paragraph("SIMULATED EVIDENCE / 架空の証跡・デモ専用", 12, WARNING);
			y -= 10;
			paragraph(report.source().en(), 18, TEXT);
			paragraph(report.source().ja(), 14, TEXT);
			y -= 14;
			row("Reference / 管理番号", subject.reference());
			row("Client, project / 顧客・プロジェクト",
					subject.clientRef() + "\n" + subject.project().en() + " / " + subject.project().ja());
			row("Agreement / 契約", subject.agreement() + " " + subject.clause());
			row("Device / 端末ID", report.deviceRef());
			row("Control / 項目", control(report.control()));
			row("Tester / 確認者", both(report.tester()));
			row("Test time / 確認日時", time(report.testedAt()));
			row("Before / 変更前", value(report.control(), subject.previousValue()));
			row("Required / 要求値", (subject.operator() == ComparisonOperator.LTE ? "≤ " : "")
					+ value(report.control(), subject.requiredValue()));
			row("Observed / 変更後", value(report.control(), report.observedValue()));
			row("Test procedure / 確認方法", both(report.procedure()));
			row("Observed result / 確認結果", both(report.result()));
			y -= 18;
			paragraph("This sample record does not verify any real device. No files were transferred.", 9, MUTED);
			paragraph("サンプルのテスト記録です。実機の設定や動作を証明するものではありません。", 9, MUTED);
		}

		private static String time(Instant instant) {
			return JST.format(instant);
		}

		private static String control(ControlCode control) {
			return switch (control) {
				case USB -> "USB storage / USBストレージ";
				case MAIL -> "Personal email uploads / 個人用メールへのアップロード";
				case LOCK -> "Screen lock / 画面ロック";
				case DISK -> "Disk encryption / ディスク暗号化";
				case FIREWALL -> "Firewall / ファイアウォール";
			};
		}

		private void paragraph(String text, float size, Color color) throws IOException {
			for (String line : wrap(text, size, RIGHT - LEFT)) {
				y -= size * 1.5f;
				line(line, LEFT, size, color);
			}
		}

		private void row(String label, String text) throws IOException {
			content.setStrokingColor(LINE);
			content.moveTo(LEFT, y);
			content.lineTo(RIGHT, y);
			content.stroke();
			y -= 5;
			List<String> labels = wrap(label, 9, VALUES - LEFT - 12);
			List<String> values = wrap(text, 10, RIGHT - VALUES);
			for (int i = 0; i < Math.max(labels.size(), values.size()); i++) {
				y -= 14;
				if (i < labels.size()) {
					line(labels.get(i), LEFT, 9, MUTED);
				}
				if (i < values.size()) {
					line(values.get(i), VALUES, 10, TEXT);
				}
			}
			y -= 9;
		}

		private void line(String text, float x, float size, Color color) throws IOException {
			content.beginText();
			content.setNonStrokingColor(color);
			content.setFont(font, size);
			content.newLineAtOffset(x, y);
			content.showText(text);
			content.endText();
		}

		/** Breaks at a space if the line has one, and otherwise between any two characters, as in Japanese. */
		private List<String> wrap(String text, float size, float width) throws IOException {
			List<String> lines = new ArrayList<>();
			for (String part : text.split("\n")) {
				StringBuilder line = new StringBuilder();
				for (int character : part.codePoints().toArray()) {
					line.appendCodePoint(printable(character));
					if (font.getStringWidth(line.toString()) / 1000 * size > width) {
						int space = line.lastIndexOf(" ");
						int end = space > 0 ? space : line.offsetByCodePoints(line.length(), -1);
						if (end > 0) {
							lines.add(line.substring(0, end));
							line.delete(0, space > 0 ? end + 1 : end);
						}
					}
				}
				lines.add(line.toString());
			}
			return lines;
		}

		/** Names can contain characters that the font lacks. */
		private int printable(int character) throws IOException {
			try {
				font.encode(Character.toString(character));
				return character;
			}
			catch (IllegalArgumentException ex) {
				return '?';
			}
		}

	}

}
