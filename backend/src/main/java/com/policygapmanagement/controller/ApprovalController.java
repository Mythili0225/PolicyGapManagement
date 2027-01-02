package com.policygapmanagement.controller;

import java.nio.charset.StandardCharsets;

import jakarta.validation.constraints.Pattern;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.policygapmanagement.dto.ApprovalRequest;
import com.policygapmanagement.dto.ApprovalResponse;
import com.policygapmanagement.security.OfficerDetails;
import com.policygapmanagement.service.ApprovalService;
import com.policygapmanagement.service.ReportHtml;
import com.policygapmanagement.service.ReportService;
import com.policygapmanagement.service.ReportText;

/** Final decision on a device (A14) and the report about it (A15). */
@RestController
@RequestMapping("/api/v1/reviews/{id}")
public class ApprovalController {

	private final ApprovalService approvals;

	private final ReportService reports;

	public ApprovalController(ApprovalService approvals, ReportService reports) {
		this.approvals = approvals;
		this.reports = reports;
	}

	@PostMapping("/approval")
	@ResponseStatus(HttpStatus.CREATED)
	ApprovalResponse approve(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody ApprovalRequest request) {
		return approvals.approve(officer.getOfficerId(), id, ifMatch, request);
	}

	/** Every call generates the report again and records that in the audit history. */
	@GetMapping("/report")
	ResponseEntity<byte[]> report(@AuthenticationPrincipal OfficerDetails officer, @PathVariable long id,
			@RequestParam @Pattern(regexp = "csv|print") String format,
			@RequestParam @Pattern(regexp = "en|ja") String lang) {
		boolean csv = "csv".equals(format);
		String report = reports.export(officer.getOfficerId(), id,
				csv ? ReportService.Format.CSV : ReportService.Format.PRINT, ReportText.of(lang));
		String name = "compliance-report-" + id + "-" + lang + (csv ? ".csv" : ".html");
		return ResponseEntity.ok()
			.contentType(new MediaType("text", csv ? "csv" : "html", StandardCharsets.UTF_8))
			.cacheControl(CacheControl.noStore().cachePrivate())
			.header("Content-Security-Policy", ReportHtml.CONTENT_POLICY + "; frame-ancestors 'none'")
			.header(HttpHeaders.CONTENT_DISPOSITION,
					(csv ? ContentDisposition.attachment() : ContentDisposition.inline()).filename(name)
						.build()
						.toString())
			.body(report.getBytes(StandardCharsets.UTF_8));
	}

}
