package com.policygapmanagement.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.policygapmanagement.dto.AssessmentRequest;
import com.policygapmanagement.dto.AssessmentResponse;
import com.policygapmanagement.security.OfficerDetails;
import com.policygapmanagement.service.AssessmentService;

/** Device assessment (A07). */
@RestController
public class AssessmentController {

	private final AssessmentService assessments;

	public AssessmentController(AssessmentService assessments) {
		this.assessments = assessments;
	}

	/** 201 for a completed assessment, 200 for a saved draft. */
	@PostMapping("/api/v1/reviews/{id}/runs")
	ResponseEntity<AssessmentResponse> run(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody AssessmentRequest request) {
		AssessmentResponse answer = assessments.run(officer.getOfficerId(), id, ifMatch, request);
		return ResponseEntity
			.status(answer instanceof AssessmentResponse.Completed ? HttpStatus.CREATED : HttpStatus.OK)
			.body(answer);
	}

}
