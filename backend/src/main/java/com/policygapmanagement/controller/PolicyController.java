package com.policygapmanagement.controller;

import jakarta.validation.constraints.Pattern;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.policygapmanagement.dto.PolicyConfirmationRequest;
import com.policygapmanagement.dto.PolicyConfirmationResponse;
import com.policygapmanagement.security.OfficerDetails;
import com.policygapmanagement.service.AgreementService;
import com.policygapmanagement.service.AgreementService.Language;
import com.policygapmanagement.service.PolicyService;

/** Security requirements of a review: confirmation (A06) and the agreement document. */
@RestController
@RequestMapping("/api/v1/reviews/{id}")
public class PolicyController {

	private final PolicyService policies;

	private final AgreementService agreements;

	public PolicyController(PolicyService policies, AgreementService agreements) {
		this.policies = policies;
		this.agreements = agreements;
	}

	@PutMapping("/policy")
	PolicyConfirmationResponse confirm(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody PolicyConfirmationRequest request) {
		return policies.confirm(officer.getOfficerId(), id, ifMatch, request);
	}

	/** Prototype addition, not one of the designed operations A01 to A16. */
	@GetMapping("/agreement")
	ResponseEntity<byte[]> agreement(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestParam @Pattern(regexp = "en|ja") String lang) {
		byte[] document = agreements.read(officer.getOfficerId(), id, "ja".equals(lang) ? Language.JA : Language.EN);
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.cacheControl(CacheControl.noStore().cachePrivate())
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.inline().filename("agreement-" + id + "-" + lang + ".pdf").build().toString())
			.body(document);
	}

}
