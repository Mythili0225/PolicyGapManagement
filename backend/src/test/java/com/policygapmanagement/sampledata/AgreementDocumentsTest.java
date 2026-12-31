package com.policygapmanagement.sampledata;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ClassPathResource;

import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.sampledata.SampleDataRegistration.Client;

import static org.assertj.core.api.Assertions.assertThat;

/** The agreement PDFs must state what the sample data registers. */
class AgreementDocumentsTest {

	private static final Map<String, String> ENGLISH = Map.of("ALLOWED", "Allowed", "BLOCKED", "Blocked", "ENABLED",
			"Enabled");

	private static final Map<String, String> JAPANESE = Map.of("ALLOWED", "許可", "BLOCKED", "禁止", "ENABLED", "有効");

	static List<Client> clients() {
		return List.of(SampleDataRegistration.CLIENT_A, SampleDataRegistration.CLIENT_B);
	}

	@ParameterizedTest
	@MethodSource("clients")
	void englishDocumentMatches(Client client) throws IOException {
		String text = text(client, "en");
		assertThat(text).contains("Information Security Addendum", "FICTIONAL SAMPLE FOR DEMONSTRATION ONLY",
				"Client " + client.client(), "Project " + client.project() + " (" + client.projectRef() + ")",
				"Agreement version " + client.version(),
				"Effective date " + date(client.effectiveDate(), "d MMMM uuuu"), "Page 1 of 2", "Page 2 of 2");
		String[] clauses = clauses(text);
		client.targets().forEach((control, target) -> assertThat(clauses[control.ordinal() + 1]).as(control.name())
			.contains(control == ControlCode.LOCK ? "At most " + target + " minutes" : ENGLISH.get(target)));
	}

	@ParameterizedTest
	@MethodSource("clients")
	void japaneseDocumentMatches(Client client) throws IOException {
		String text = text(client, "ja");
		assertThat(text).contains("情報セキュリティ特約", "デモ用の架空文書", "顧客名 " + client.client(),
				"プロジェクト名 " + client.projectJa() + " (" + client.projectRef() + ")", "契約書バージョン " + client.version(),
				"適用開始日 " + date(client.effectiveDate(), "uuuu年M月d日"), "1 / 2 ページ", "2 / 2 ページ");
		String[] clauses = clauses(text);
		client.targets().forEach((control, target) -> assertThat(clauses[control.ordinal() + 1]).as(control.name())
			.contains(control == ControlCode.LOCK ? target + "分以下" : JAPANESE.get(target)));
	}

	/** Also checks that every font is embedded, so Japanese is readable on any computer. */
	private static String text(Client client, String language) throws IOException {
		String file = "agreements/" + client.version().toLowerCase(Locale.ROOT).replace(' ', '-') + "-" + language
				+ ".pdf";
		try (PDDocument document = Loader.loadPDF(new ClassPathResource(file).getContentAsByteArray())) {
			for (PDPage page : document.getPages()) {
				for (COSName font : page.getResources().getFontNames()) {
					assertThat(page.getResources().getFont(font).isEmbedded()).as(font.getName()).isTrue();
				}
			}
			return new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
		}
	}

	/** Index 1 to 5: the text of clause 4.1 to 4.5. */
	private static String[] clauses(String text) {
		String[] clauses = text.split("§4\\.");
		assertThat(clauses).hasSize(6);
		for (int i = 1; i <= 5; i++) {
			assertThat(clauses[i]).startsWith(i + " ");
		}
		return clauses;
	}

	private static String date(LocalDate date, String pattern) {
		return date.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH));
	}

}
