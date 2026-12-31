package com.policygapmanagement.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.policygapmanagement.dto.CorrectionRequest;
import com.policygapmanagement.dto.CorrectionResponse;
import com.policygapmanagement.dto.SimulationRequest;
import com.policygapmanagement.dto.SimulationResponse;
import com.policygapmanagement.security.OfficerDetails;
import com.policygapmanagement.service.CorrectionService;
import com.policygapmanagement.service.SimulationService;

/** Correction request (A08) and simulated IT response (A09). */
@RestController
public class CorrectionController {

	private final CorrectionService corrections;

	private final SimulationService simulations;

	public CorrectionController(CorrectionService corrections, SimulationService simulations) {
		this.corrections = corrections;
		this.simulations = simulations;
	}

	@PostMapping("/api/v1/reviews/{id}/corrections")
	@ResponseStatus(HttpStatus.CREATED)
	CorrectionResponse create(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody CorrectionRequest request) {
		return corrections.create(officer.getOfficerId(), id, ifMatch, request);
	}

	@PostMapping("/api/v1/corrections/{id}/simulate")
	@ResponseStatus(HttpStatus.CREATED)
	SimulationResponse simulate(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody SimulationRequest request) {
		return simulations.simulate(officer.getOfficerId(), id, ifMatch, request);
	}

}
