package com.policygapmanagement.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.policygapmanagement.entity.Assignment;
import com.policygapmanagement.entity.Policy;
import com.policygapmanagement.entity.Review;
import com.policygapmanagement.exception.RecordMissingException;
import com.policygapmanagement.repository.ReviewRepository;

/**
 * Reads the fictional agreement PDFs of the prototype. {@code agreements/index.json} lists the file of each
 * agreement version. Nothing from a request becomes part of a file name.
 */
@Service
public class AgreementService {

	private static final String FOLDER = "agreements/";

	private final ReviewRepository reviews;

	private final Map<Key, String> files;

	/** Languages with a document. */
	public enum Language {

		EN, JA

	}

	private record Key(String clientRef, String projectRef, String version) {
	}

	private record Entry(String clientRef, String projectRef, String version, String file) {

		Key key() {
			return new Key(clientRef, projectRef, version);
		}

	}

	/** Fails at startup if a listed document is missing. */
	public AgreementService(ReviewRepository reviews, JsonMapper json) throws IOException {
		this.reviews = reviews;
		try (InputStream index = new ClassPathResource(FOLDER + "index.json").getInputStream()) {
			this.files = json.readValue(index, new TypeReference<List<Entry>>() {
			}).stream().collect(Collectors.toMap(Entry::key, Entry::file, (first, second) -> {
				throw new IllegalStateException("Two documents for one agreement version");
			}));
		}
		for (String file : files.values()) {
			for (Language language : Language.values()) {
				if (!document(file, language).exists()) {
					throw new IllegalStateException("Missing document " + document(file, language));
				}
			}
		}
	}

	/** The agreement of a review of this officer. Its version comes from the review, never from the request. */
	@Transactional(readOnly = true)
	public byte[] read(long officerId, long reviewId, Language language) {
		Review review = reviews.findByIdAndOfficerId(reviewId, officerId).orElseThrow(RecordMissingException::new);
		Assignment assignment = review.getAssignment();
		Policy policy = review.getPolicy();
		// The assignment decides the client and project, so a wrongly linked policy finds no document.
		String file = files
			.get(new Key(assignment.getClientRef(), assignment.getProjectRef(), policy.getVersion()));
		if (file == null || !policy.getClientRef().equals(assignment.getClientRef())
				|| !policy.getProjectRef().equals(assignment.getProjectRef())) {
			throw new RecordMissingException();
		}
		try {
			return document(file, language).getContentAsByteArray();
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot read the agreement of review " + reviewId, ex);
		}
	}

	private static ClassPathResource document(String file, Language language) {
		return new ClassPathResource(FOLDER + file + "-" + language.name().toLowerCase(Locale.ROOT) + ".pdf");
	}

}
