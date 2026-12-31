package com.policygapmanagement.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.policygapmanagement.dto.AcceptanceResponse;
import com.policygapmanagement.dto.EvidenceMarkRequest;
import com.policygapmanagement.dto.EvidenceMarkResponse;
import com.policygapmanagement.dto.ReturnRequest;
import com.policygapmanagement.dto.ReturnResponse;
import com.policygapmanagement.security.OfficerDetails;
import com.policygapmanagement.service.EvidenceService;

/** Test reports (A10), their review marks (A11) and the decision on an IT response (A12, A13). */
@RestController
public class EvidenceController {

	private final EvidenceService evidence;

	public EvidenceController(EvidenceService evidence) {
		this.evidence = evidence;
	}

	@GetMapping("/api/v1/evidence/{id}")
	ResponseEntity<byte[]> read(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id) {
		byte[] report = evidence.read(officer.getOfficerId(), id);
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.cacheControl(CacheControl.noStore().cachePrivate())
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.inline().filename("evidence-" + id + ".pdf").build().toString())
			.body(report);
	}

	@PutMapping("/api/v1/evidence/{id}/review")
	EvidenceMarkResponse mark(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody EvidenceMarkRequest request) {
		return evidence.mark(officer.getOfficerId(), id, ifMatch, request);
	}

	@PostMapping("/api/v1/responses/{id}/return")
	ReturnResponse returnToIt(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody ReturnRequest request) {
		return evidence.returnToIt(officer.getOfficerId(), id, ifMatch, request);
	}

	/** Takes no values. Everything that is compared comes from the stored reports. */
	@PostMapping("/api/v1/responses/{id}/accept")
	@ResponseStatus(HttpStatus.CREATED)
	AcceptanceResponse accept(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
		return evidence.accept(officer.getOfficerId(), id, ifMatch);
	}

}
