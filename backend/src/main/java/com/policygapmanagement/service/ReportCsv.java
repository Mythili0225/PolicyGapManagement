package com.policygapmanagement.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.entity.Assessment;
import com.policygapmanagement.entity.Assignment;
import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.entity.Policy;
import com.policygapmanagement.entity.Setting;

/**
 * Report as CSV: a header and one row for each control. Every row repeats what applies to the whole review, so it
 * can be read, sorted and filtered on its own.
 */
final class ReportCsv {

	/** Without it, Excel does not recognize UTF-8 and garbles Japanese. */
	private static final String BYTE_ORDER_MARK = "\uFEFF";

	private static final String FORMULA_MARKERS = "=+-@＝＋－＠";

	private final ReportData data;

	private final ReportText text;

	private final List<String> header = new ArrayList<>();

	private final List<List<String>> rows = new ArrayList<>();

	private ReportCsv(ReportData data, ReportText text) {
		this.data = data;
		this.text = text;
		data.controls().forEach(control -> rows.add(new ArrayList<>()));
	}

	static String write(ReportData data, ReportText text) {
		return new ReportCsv(data, text).write();
	}

	private String write() {
		addReview();
		addControls();
		addCorrections();
		add("simulation", text.get("simulation.short"));
		StringBuilder csv = new StringBuilder(BYTE_ORDER_MARK).append(line(header));
		rows.forEach(row -> csv.append(line(row)));
		return csv.toString();
	}

	private void addReview() {
		Assignment assignment = data.review().getAssignment();
		Policy policy = data.review().getPolicy();
		add("title", text.get("title"));
		add("reference", data.reference());
		add("generatedAt", text.time(data.generatedAt()));
		add("status", text.get("status.APPROVED"));
		add("client", assignment.getClientRef());
		add("projectId", assignment.getProjectRef());
		add("projectName", name(assignment.getProjectName()));
		add("employeeId", assignment.getEmployeeRef());
		add("employeeName", name(assignment.getEmployeeName()));
		add("deviceId", assignment.getDeviceRef());
		add("startDate", text.date(assignment.getStartDate()));
		add("endDate", text.date(assignment.getEndDate()));
		add("version", policy.getVersion());
		add("effectiveDate", text.date(policy.getEffectiveDate()));
		add("confirmedAt", text.time(data.review().getConfirmedAt()));
		add("initialAssessment", passed(data.initialRun()));
		add("finalAssessment", passed(data.approvedRun()));
		add("approvedRun", "RUN-" + data.approvedRun().getId());
		add("compliance", text.get("compliant"));
		add("approvedBy", name(data.approval().getOfficer().getOfficerName()));
		add("approvedAt", text.time(data.approval().getApprovedAt()));
	}

	private void addControls() {
		addEach("controlCode", control -> control.code().name());
		addEach("control", control -> text.get("control", control.code()));
		addEach("clause", control -> control.rule().getClause());
		addEach("operator", control -> text.get("operator", control.rule().getOperator()));
		addEach("required", control -> text.value(control.code(), control.rule().getTargetValue()));
		addEach("unit", control -> text.unit(control.code()));
		addEach("initialValue", control -> text.value(control.code(), control.initial().getEffectiveValue()));
		addEach("initialResult", control -> text.get("outcome", control.initial().getOutcome()));
		addEach("source", control -> setting(control).getSource());
		addEach("observedAt", control -> text.time(setting(control).getObservedAt()));
		addEach("verifiedValue", control -> text.value(control.code(), control.approved().getEffectiveValue()));
		addEach("finalResult", control -> text.get("outcome", control.approved().getOutcome()));
		addEach("evidenceId", control -> proof(control, report -> "EV-" + report.getId()));
		addEach("responseVersion", control -> proof(control, report -> "" + report.getResponse().getVersion()));
		addEach("testedAt", control -> proof(control, report -> text.time(report.getTestedAt())));
	}

	private void addCorrections() {
		addEach("requests", control -> history(control, request -> text.get("correctionStatus", request.correction().getStatus())));
		addEach("dueDate", control -> history(control, request -> text.date(request.correction().getDueDate())));
		addEach("instructions", control -> history(control, request -> request.correction().getInstructions()));
		addEach("decisions", control -> history(control, request -> request.replies()
			.stream()
			.map(reply -> text.get("versionDecision", String.valueOf(reply.response().getVersion()),
					text.get("decision", reply.response().getDecision())))
			.collect(Collectors.joining(", "))));
		addEach("returnReasons", control -> history(control, request -> request.replies()
			.stream()
			.filter(reply -> reply.response().getReturnReason() != null)
			.map(reply -> text.get("versionReason", String.valueOf(reply.response().getVersion()),
					reply.response().getReturnReason()))
			.collect(Collectors.joining(" / "))));
	}

	/** The same value in every row. */
	private void add(String label, String value) {
		addEach(label, control -> value);
	}

	private void addEach(String label, Function<ReportData.Control, String> value) {
		header.add(text.get(label));
		for (int i = 0; i < rows.size(); i++) {
			rows.get(i).add(value.apply(data.controls().get(i)));
		}
	}

	private String proof(ReportData.Control control, Function<Evidence, String> value) {
		return control.evidence() == null ? text.get("notRequired") : value.apply(control.evidence().evidence());
	}

	/** One part for each request that covers the control, each with its number. */
	private String history(ReportData.Control control, Function<ReportData.Request, String> value) {
		String parts = data.requests()
			.stream()
			.filter(request -> request.covers(control.code()))
			.map(request -> Map.entry("CA-" + request.correction().getId(), value.apply(request)))
			.filter(part -> !part.getValue().isEmpty())
			.map(part -> part.getKey() + ": " + part.getValue())
			.collect(Collectors.joining("\n"));
		return parts.isEmpty() ? text.get("none") : parts;
	}

	/** Words instead of 2/5, which a spreadsheet would turn into a date. */
	private String passed(Assessment run) {
		return text.get("passed", run.getPassedCount(), data.controls().size());
	}

	private String name(LocalizedName name) {
		return text.name(name);
	}

	private static Setting setting(ReportData.Control control) {
		return control.initial().getSetting();
	}

	private static String line(List<String> cells) {
		return cells.stream().map(ReportCsv::cell).collect(Collectors.joining(",", "", "\r\n"));
	}

	/** Quotes a value. One that a spreadsheet could run as a formula gets an apostrophe, which makes it text. */
	static String cell(String value) {
		boolean formula = value.startsWith("\t") || value.startsWith("\r") || value.startsWith("\n")
				|| value.codePoints()
					.dropWhile(ReportCsv::isInvisible)
					.limit(1)
					.anyMatch(character -> FORMULA_MARKERS.indexOf(character) >= 0);
		return '"' + (formula ? "'" : "") + value.replace("\"", "\"\"") + '"';
	}

	private static boolean isInvisible(int character) {
		return Character.isWhitespace(character) || Character.isSpaceChar(character)
				|| Character.isISOControl(character) || Character.getType(character) == Character.FORMAT;
	}

}
