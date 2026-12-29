package com.policygapmanagement.service;

import java.util.List;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.dto.ReviewListResponse;
import com.policygapmanagement.dto.ReviewListResponse.Counts;
import com.policygapmanagement.dto.ReviewListResponse.Item;
import com.policygapmanagement.entity.Assignment;
import com.policygapmanagement.repository.AssignedReview;
import com.policygapmanagement.repository.ReviewRepository;

/** Reads the reviews assigned to an officer. */
@Service
public class ReviewService {

	private final ReviewRepository reviews;

	public ReviewService(ReviewRepository reviews) {
		this.reviews = reviews;
	}

	/** Reviews of one officer with their counts. An empty client or null status matches all. */
	@Transactional(readOnly = true)
	public ReviewListResponse list(long officerId, String clientRef, ReviewStatus status) {
		List<AssignedReview> found = reviews.findAssigned(officerId, StringUtils.hasText(clientRef) ? clientRef : null,
				status);
		return new ReviewListResponse(counts(found), found.stream().map(ReviewService::item).toList());
	}

	/** Counts the rows already read, so the summary can never differ from the list. */
	private static Counts counts(List<AssignedReview> found) {
		Predicate<AssignedReview> approved = review -> review.status() == ReviewStatus.APPROVED;
		return new Counts(devices(found, review -> true), found.stream().filter(approved.negate()).count(),
				devices(found, approved), found.stream().mapToLong(AssignedReview::openGapCount).sum());
	}

	private static long devices(List<AssignedReview> found, Predicate<AssignedReview> condition) {
		return found.stream().filter(condition).map(review -> review.assignment().getDeviceRef()).distinct().count();
	}

	private static Item item(AssignedReview review) {
		Assignment assignment = review.assignment();
		return new Item(review.reviewId(), assignment.getClientRef(), assignment.getProjectRef(),
				assignment.getProjectName(), assignment.getEmployeeRef(), assignment.getEmployeeName(),
				assignment.getDeviceRef(), review.status(), review.passedCount(), ControlCode.values().length,
				review.openGapCount(), review.revision());
	}

}
