package com.policygapmanagement.service;

import java.text.MessageFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ResourceBundle;

import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.LocalizedName;

/** Labels, values and times of a report in one language. The labels are in {@code reports/text_*.properties}. */
public enum ReportText {

	EN(Locale.ENGLISH), JA(Locale.JAPANESE);

	private static final ZoneId JAPAN = ZoneId.of("Asia/Tokyo");

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss 'JST'")
		.withZone(JAPAN);

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");

	private final Locale locale;

	private final ResourceBundle labels;

	ReportText(Locale locale) {
		this.locale = locale;
		this.labels = ResourceBundle.getBundle("reports/text", locale,
				ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
	}

	/** @param language {@code en} or {@code ja} */
	public static ReportText of(String language) {
		return valueOf(language.toUpperCase(Locale.ROOT));
	}

	String language() {
		return locale.getLanguage();
	}

	String get(String key, Object... values) {
		String text = labels.getString(key);
		return values.length == 0 ? text : new MessageFormat(text, locale).format(values);
	}

	/** Such as {@code outcome.PASS}. */
	String get(String group, Enum<?> code) {
		return get(group + "." + code.name());
	}

	String name(LocalizedName name) {
		return this == JA ? name.ja() : name.en();
	}

	String time(Instant instant) {
		return TIME.format(instant);
	}

	String date(LocalDate date) {
		return date == null ? get("notSet") : DATE.format(date);
	}

	/** Without a unit, so that a spreadsheet can use a number. */
	String value(ControlCode control, String value) {
		return control == ControlCode.LOCK ? value : get("value." + value);
	}

	String unit(ControlCode control) {
		return control == ControlCode.LOCK ? get("minutes") : "";
	}

	String valueWithUnit(ControlCode control, String value) {
		return control == ControlCode.LOCK ? value + " " + get("minutes") : value(control, value);
	}

}
