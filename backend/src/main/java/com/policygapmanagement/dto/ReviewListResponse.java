package com.policygapmanagement.dto;

import java.util.List;

import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.ReviewStatus;

/** Output of A04. The counts describe exactly the listed items. */
public record ReviewListResponse(Counts counts, List<Item> items) {

	/** One device can have several reviews, so the pending reviews and approved devices need not add up. */
	public record Counts(long totalDevices, long pendingReviews, long approvedDevices, long openGaps) {
	}

	/**
	 * One review.
	 * @param passedCount null if the device has not been assessed, which is not the same as zero passes
	 */
	public record Item(Long reviewId, String clientRef, String projectRef, LocalizedName projectName,
			String employeeRef, LocalizedName employeeName, String deviceRef, ReviewStatus status, Integer passedCount,
			int requiredCount, long openGapCount, long revision) {
	}

}
