package com.policygapmanagement.common;

import org.springframework.util.StringUtils;

/** A display name in both languages. Neither is empty, because a missing one is replaced. */
public record LocalizedName(String en, String ja) {

	/** Replaces a missing name with the other language, or with the reference if both are missing. */
	public static LocalizedName of(String en, String ja, String reference) {
		return new LocalizedName(firstPresent(en, ja, reference), firstPresent(ja, en, reference));
	}

	private static String firstPresent(String first, String second, String reference) {
		if (StringUtils.hasText(first)) {
			return first;
		}
		return StringUtils.hasText(second) ? second : reference;
	}

}
