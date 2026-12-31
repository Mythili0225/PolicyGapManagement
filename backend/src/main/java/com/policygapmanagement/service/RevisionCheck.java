package com.policygapmanagement.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.policygapmanagement.entity.Review;
import com.policygapmanagement.exception.StaleRevisionException;

/** The {@code If-Match} check of every command. */
final class RevisionCheck {

	private static final Pattern IF_MATCH = Pattern.compile("\"(\\d{1,18})\"");

	private RevisionCheck() {
	}

	/** A missing or unreadable header counts as outdated, because it does not show what the officer saw. */
	static void require(String ifMatch, Review review) {
		Matcher matcher = IF_MATCH.matcher(ifMatch == null ? "" : ifMatch);
		if (!matcher.matches() || Long.parseLong(matcher.group(1)) != review.getRevision()) {
			throw new StaleRevisionException(review.getRevision());
		}
	}

}
