package com.policygapmanagement.controller;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.dto.ReviewDetailResponse;
import com.policygapmanagement.dto.ReviewListResponse;
import com.policygapmanagement.security.OfficerDetails;
import com.policygapmanagement.service.ReviewService;

/** Reviews of the signed-in officer (A04 and A05). */
@RestController
@RequestMapping("/api/v1/reviews")
public class ReviewController {

	private final ReviewService reviews;

	public ReviewController(ReviewService reviews) {
		this.reviews = reviews;
	}

	/** The officer always comes from the session, never from the request. */
	@GetMapping
	ReviewListResponse list(@AuthenticationPrincipal OfficerDetails officer,
			@RequestParam(required = false) @Size(max = 40) @Pattern(regexp = "\\P{Cntrl}*") String clientRef,
			@RequestParam(required = false) ReviewStatus status) {
		return reviews.list(officer.getOfficerId(), clientRef, status);
	}

	@GetMapping("/{id}")
	ReviewDetailResponse detail(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id) {
		return reviews.detail(officer.getOfficerId(), id);
	}

}
