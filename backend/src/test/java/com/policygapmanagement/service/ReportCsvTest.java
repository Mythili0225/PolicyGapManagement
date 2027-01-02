package com.policygapmanagement.service;

import java.util.Collections;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ReportCsvTest {

	@ParameterizedTest
	@ValueSource(strings = { "=1+1", "+1", "-1", "@SUM(A1)", "=HYPERLINK(\"http://x\")", " =1", "\t=1", "\n=1", "\u00A0=1",
			"\u3000=1", "\u200B=1", "\uFEFF=1", "＝1", "＋1", "－1", "＠A", "\tA", "\rA" })
	void turnsFormulasIntoText(String value) {
		assertThat(ReportCsv.cell(value)).isEqualTo("\"'" + value.replace("\"", "\"\"") + "\"");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "Client A", "PRJ-001", "a=b", "5", "§4.1", "山田 葵", "1行目\n=2行目", "—" })
	void keepsOtherValues(String value) {
		assertThat(ReportCsv.cell(value)).isEqualTo("\"" + value + "\"");
	}

	@Test
	void doublesQuotes() {
		assertThat(ReportCsv.cell("a \"b\", c")).isEqualTo("\"a \"\"b\"\", c\"");
	}

	@Test
	void hasTheSameTextsInBothLanguages() {
		TreeSet<String> english = new TreeSet<>(Collections.list(bundle("en").getKeys()));
		assertThat(new TreeSet<>(Collections.list(bundle("ja").getKeys()))).isEqualTo(english);
		assertThat(ReportText.JA.get("passed", 2, 5)).isEqualTo("5項目中2項目が適合");
		assertThat(ReportText.EN.get("passed", 2, 5)).isEqualTo("2 of 5 passed");
	}

	private static ResourceBundle bundle(String language) {
		return ResourceBundle.getBundle("reports/text", Locale.of(language),
				ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
	}

}
