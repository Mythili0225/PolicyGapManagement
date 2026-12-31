package com.policygapmanagement.service;

import java.util.regex.Pattern;

/** Checks longer texts an officer writes. */
final class OfficerText {

	/** Line breaks and tabs are part of a normal text. */
	private static final Pattern UNUSABLE = Pattern.compile("[\\p{Cntrl}&&[^\n\t]]");

	private OfficerText() {
	}

	/** The text as it is stored, or null if it is blank, too long or contains control characters. */
	static String clean(String text, int maxCharacters) {
		String clean = text == null ? "" : text.replace("\r\n", "\n").strip();
		return clean.isEmpty() || clean.codePointCount(0, clean.length()) > maxCharacters
				|| UNUSABLE.matcher(clean).find() ? null : clean;
	}

}
