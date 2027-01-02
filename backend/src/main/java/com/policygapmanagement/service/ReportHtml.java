package com.policygapmanagement.service;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.web.util.HtmlUtils;

import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.Assignment;
import com.policygapmanagement.entity.Correction;
import com.policygapmanagement.entity.CorrectionItem;
import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.entity.Policy;
import com.policygapmanagement.entity.Response;
import com.policygapmanagement.entity.Setting;

/**
 * Report as one self-contained HTML page for printing or saving as a PDF. It has no scripts and loads nothing.
 * Every text goes through {@link #text(String)}, which escapes it.
 */
public final class ReportHtml {

	/** Even if markup slipped through, the page could not run a script or contact any server. */
	public static final String CONTENT_POLICY = "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'";

	private static final String STYLE = """
			@page { size: A4; margin: 14mm 12mm 16mm;
			  @bottom-right { content: counter(page) " / " counter(pages); font: 8pt sans-serif; color: #506878; } }
			* { box-sizing: border-box; }
			body { max-width: 190mm; margin: 0 auto; padding: 24px 16px; background: white; color: #162f40;
			  font: 10pt/1.5 'Segoe UI', 'BIZ UDPGothic', 'Yu Gothic UI', 'Yu Gothic', Meiryo, 'Hiragino Sans', 'Noto Sans JP', 'Noto Sans CJK JP', sans-serif;
			  overflow-wrap: anywhere; -webkit-print-color-adjust: exact; print-color-adjust: exact; }
			:lang(ja) { line-break: strict; }
			h1 { margin: 0; font-size: 18pt; line-height: 1.3; }
			h2 { margin: 20px 0 6px; padding-bottom: 3px; border-bottom: 2px solid #006e64; color: #075c55; font-size: 12pt; }
			h3 { margin: 14px 0 6px; font-size: 10.5pt; }
			h2, h3 { break-after: avoid; }
			p { margin: 6px 0; }
			.meta { color: #506878; }
			.status { margin: 12px 0; padding: 9px 13px; border-left: 4px solid #006e64; background: #def4eb; font-weight: bold; }
			.simulated { margin: 12px 0; padding: 9px 13px; border: 1px solid #894706; background: #fff0cf; color: #894706; }
			dl { display: grid; grid-template-columns: 1fr 1fr; gap: 0 18px; margin: 0; }
			dl > div { display: grid; grid-template-columns: 42% 1fr; gap: 8px; padding: 4px 0; border-bottom: 1px solid #dae4e5; break-inside: avoid; }
			dt { color: #506878; }
			dd { margin: 0; font-weight: 600; }
			table { width: 100%; margin: 6px 0 10px; border-collapse: collapse; font-size: 8.5pt; }
			thead { display: table-header-group; }
			tr, .keep { break-inside: avoid; }
			th, td { padding: 5px 6px; border: 1px solid #c3d2d4; text-align: left; vertical-align: top; }
			thead th { background: #edf2f6; overflow-wrap: break-word; }
			.id { min-width: 15mm; }
			.pass, .gap { font-weight: bold; white-space: nowrap; }
			.pass { color: #006451; }
			.gap { color: #a12439; }
			.text { white-space: pre-wrap; }
			footer { margin-top: 20px; padding-top: 8px; border-top: 1px solid #c3d2d4; color: #506878; font-size: 8.5pt; }
			@media print { body { max-width: none; padding: 0; } }
			@media screen and (max-width: 600px) { dl { grid-template-columns: 1fr; } .scroll { overflow-x: auto; } table { min-width: 560px; } }
			""";

	private final ReportData data;

	private final ReportText text;

	private final StringBuilder html = new StringBuilder();

	private ReportHtml(ReportData data, ReportText text) {
		this.data = data;
		this.text = text;
	}

	static String write(ReportData data, ReportText text) {
		return new ReportHtml(data, text).write();
	}

	private String write() {
		html.append("<!DOCTYPE html>\n<html lang=\"").append(text.language()).append("\">\n<head>\n");
		html.append("<meta charset=\"UTF-8\">\n<meta http-equiv=\"Content-Security-Policy\" content=\"")
			.append(CONTENT_POLICY)
			.append("\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n");
		html.append("<title>").append(text(text.get("title") + " " + data.reference())).append("</title>\n<style>\n");
		html.append(STYLE).append("</style>\n</head>\n<body>\n");
		heading();
		assignment();
		assessment();
		corrections();
		approval();
		html.append("<footer>").append(label("footer")).append("</footer>\n</body>\n</html>\n");
		return html.toString();
	}

	private void heading() {
		html.append("<header>\n<h1>").append(label("title")).append("</h1>\n<p class=\"meta\">");
		html.append(label("reference")).append(": ").append(text(data.reference())).append(" · ");
		html.append(label("generatedAt")).append(": ").append(text(text.time(data.generatedAt()))).append("</p>\n");
		html.append("<p class=\"status\">")
			.append(label("status"))
			.append(": ")
			.append(label("status.APPROVED"))
			.append(" · ")
			.append(label("compliance"))
			.append(": ")
			.append(label("compliant"))
			.append("</p>\n");
		html.append("<p class=\"simulated\">").append(label("simulation.full")).append("</p>\n</header>\n");
	}

	private void assignment() {
		Assignment assignment = data.review().getAssignment();
		Policy policy = data.review().getPolicy();
		section("assignment");
		html.append("<dl>\n");
		entry("client", assignment.getClientRef());
		entry("deviceId", assignment.getDeviceRef());
		entry("projectId", assignment.getProjectRef());
		entry("projectName", text.name(assignment.getProjectName()));
		entry("employeeId", assignment.getEmployeeRef());
		entry("employeeName", text.name(assignment.getEmployeeName()));
		entry("startDate", text.date(assignment.getStartDate()));
		entry("endDate", text.date(assignment.getEndDate()));
		html.append("</dl>\n");
		section("agreement");
		html.append("<dl>\n");
		entry("version", policy.getVersion());
		entry("effectiveDate", text.date(policy.getEffectiveDate()));
		entry("confirmedAt", text.time(data.review().getConfirmedAt()));
		html.append("</dl>\n");
	}

	private void assessment() {
		Setting setting = data.controls().getFirst().initial().getSetting();
		section("assessment");
		html.append("<dl>\n");
		entry("initialAssessment", run(data.initialRun()));
		entry("finalAssessment", run(data.approvedRun()));
		entry("source", setting.getSource());
		entry("observedAt", text.time(setting.getObservedAt()));
		html.append("</dl>\n");
		table("clause", "control", "required", "initialValue", "initialResult", "verifiedValue", "finalResult",
				"evidenceId");
		for (ReportData.Control control : data.controls()) {
			ControlCode code = control.code();
			row(text(control.rule().getClause()), text(text.get("control", code)),
					text(text.get("requirement." + control.rule().getOperator(),
							text.valueWithUnit(code, control.rule().getTargetValue()))),
					text(text.valueWithUnit(code, control.initial().getEffectiveValue())),
					outcome(control.initial().getOutcome()),
					text(text.valueWithUnit(code, control.approved().getEffectiveValue())),
					outcome(control.approved().getOutcome()),
					control.evidence() == null ? label("notRequired") : text(proof(control.evidence().evidence())));
		}
		endTable();
	}

	private void corrections() {
		section("corrections");
		if (data.requests().isEmpty()) {
			html.append("<p>").append(label("noCorrections")).append("</p>\n");
		}
		for (ReportData.Request request : data.requests()) {
			Correction correction = request.correction();
			html.append("<div class=\"keep\">\n<h3>")
				.append(text(text.get("request", "CA-" + correction.getId())))
				.append("</h3>\n<dl>\n");
			entry("requestStatus", text.get("correctionStatus", correction.getStatus()));
			entry("dueDate", text.date(correction.getDueDate()));
			entry("owner", text.get("ownerTeam." + correction.getOwnerTeam()));
			html.append("</dl>\n<p><b>")
				.append(label("instructions"))
				.append("</b></p>\n<p class=\"text\">")
				.append(text(correction.getInstructions()))
				.append("</p>\n</div>\n");
			table("gap", "clause", "previousValue", "requestedValue");
			for (CorrectionItem item : request.items()) {
				ControlCode code = ReportData.controlOf(item);
				row(text(text.get("control", code)), text(item.getFinding().getSetting().getRule().getClause()),
						text(text.valueWithUnit(code, item.getFinding().getEffectiveValue())),
						text(text.valueWithUnit(code, item.getRequestedValue())));
			}
			endTable();
			request.replies().forEach(this::reply);
		}
	}

	private void reply(ReportData.Reply reply) {
		Response response = reply.response();
		html.append("<div class=\"keep\">\n<h3>")
			.append(text(text.get("responseHeading", String.valueOf(response.getVersion()),
					text.get("decision", response.getDecision()))))
			.append("</h3>\n<p>")
			.append(label("submittedAt"))
			.append(": ")
			.append(text(text.time(response.getSubmittedAt())))
			.append("</p>\n");
		if (response.getReturnReason() != null) {
			html.append("<p class=\"text\"><b>")
				.append(label("returnReason"))
				.append(":</b> ")
				.append(text(response.getReturnReason()))
				.append("</p>\n");
		}
		table("evidenceId", "control", "deviceId", "observedValue", "tester", "testedAt", "reviewedAt", "decision");
		for (ReportData.Report report : reply.reports()) {
			Evidence evidence = report.evidence();
			boolean reviewed = report.mark() != null && report.mark().getReviewedAt() != null;
			row(text("EV-" + evidence.getId()), text(text.get("control", report.control())),
					"<div class=\"id\">" + text(evidence.getDeviceRef()) + "</div>",
					text(text.valueWithUnit(report.control(), evidence.getObservedValue())),
					text(evidence.getTester()), text(text.time(evidence.getTestedAt())),
					reviewed ? text(text.time(report.mark().getReviewedAt())) : label("notReviewed"),
					"<span class=\"" + (response.getDecision() == ResponseDecision.ACCEPTED ? "pass" : "gap") + "\">"
							+ text(text.get("decision", response.getDecision())) + "</span>");
		}
		endTable();
		html.append("</div>\n");
	}

	private void approval() {
		html.append("<div class=\"keep\">\n");
		section("approval");
		html.append("<dl>\n");
		entry("approvedBy", text.name(data.approval().getOfficer().getOfficerName()));
		entry("approvedAt", text.time(data.approval().getApprovedAt()));
		entry("approvedRun", "RUN-" + data.approvedRun().getId());
		entry("compliance", text.get("compliant"));
		html.append("</dl>\n</div>\n");
	}

	private String run(Assessment run) {
		return text.get("runSummary", "RUN-" + run.getId(),
				text.get("passed", run.getPassedCount(), data.controls().size()), text.time(run.getAssessedAt()));
	}

	private String proof(Evidence evidence) {
		return text.get("proof", "EV-" + evidence.getId(), String.valueOf(evidence.getResponse().getVersion()),
				text.time(evidence.getTestedAt()));
	}

	private String outcome(FindingOutcome outcome) {
		return "<span class=\"" + (outcome == FindingOutcome.PASS ? "pass" : "gap") + "\">"
				+ text(text.get("outcome", outcome)) + "</span>";
	}

	private void section(String label) {
		html.append("<h2>").append(label("section." + label)).append("</h2>\n");
	}

	private void entry(String label, String value) {
		html.append("<div><dt>").append(label(label)).append("</dt><dd>").append(text(value)).append("</dd></div>\n");
	}

	private void table(String... columns) {
		html.append("<div class=\"scroll\"><table>\n<thead><tr>")
			.append(List.of(columns)
				.stream()
				.map(column -> "<th scope=\"col\">" + label(column) + "</th>")
				.collect(Collectors.joining()))
			.append("</tr></thead>\n<tbody>\n");
	}

	/** @param cells already escaped */
	private void row(String... cells) {
		html.append("<tr><td>").append(String.join("</td><td>", cells)).append("</td></tr>\n");
	}

	private void endTable() {
		html.append("</tbody>\n</table></div>\n");
	}

	private String label(String key) {
		return text(text.get(key));
	}

	private static String text(String value) {
		return HtmlUtils.htmlEscape(value, "UTF-8");
	}

}
