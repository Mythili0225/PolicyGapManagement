-- Every timestamp is an instant. The application stores UTC and shows Japan Standard Time.

COMMENT ON TABLE officer IS 'Security officers. The only accounts that can sign in.';
COMMENT ON COLUMN officer.officer_id IS 'Primary key.';
COMMENT ON COLUMN officer.login_name IS 'Unique sign-in name.';
COMMENT ON COLUMN officer.password_hash IS 'One-way password hash. Never log it.';
COMMENT ON COLUMN officer.role IS 'Always SECURITY_OFFICER.';
COMMENT ON COLUMN officer.active IS 'Only active officers can sign in.';

COMMENT ON TABLE assignment IS 'Read-only fictional snapshot of an employee, device, client and project. A transfer creates another row.';
COMMENT ON COLUMN assignment.assignment_id IS 'Primary key.';
COMMENT ON COLUMN assignment.employee_ref IS 'Employee reference.';
COMMENT ON COLUMN assignment.employee_name IS 'Employee name for display.';
COMMENT ON COLUMN assignment.device_ref IS 'Device reference. Evidence must match it before acceptance.';
COMMENT ON COLUMN assignment.client_ref IS 'Client reference.';
COMMENT ON COLUMN assignment.project_ref IS 'Project reference.';
COMMENT ON COLUMN assignment.start_date IS 'First day of the assignment.';
COMMENT ON COLUMN assignment.end_date IS 'Last day of the assignment, if known.';

COMMENT ON TABLE policy IS 'One version of a client agreement for a project. Frozen once a review confirms it.';
COMMENT ON COLUMN policy.policy_id IS 'Primary key.';
COMMENT ON COLUMN policy.client_ref IS 'Client reference. Must match the assignment under review.';
COMMENT ON COLUMN policy.project_ref IS 'Project reference. Must match the assignment under review.';
COMMENT ON COLUMN policy.version IS 'Agreement version.';
COMMENT ON COLUMN policy.effective_date IS 'Date from which this version applies.';

COMMENT ON TABLE rule IS 'One required control in a policy. Each policy has five.';
COMMENT ON COLUMN rule.rule_id IS 'Primary key.';
COMMENT ON COLUMN rule.policy_id IS 'Policy this rule belongs to.';
COMMENT ON COLUMN rule.control_code IS 'USB, MAIL, LOCK, DISK or FIREWALL (BR-01 to BR-05).';
COMMENT ON COLUMN rule.clause IS 'Clause of the agreement that sets the requirement.';
COMMENT ON COLUMN rule.operator IS 'EQ for codes, LTE for the maximum idle minutes.';
COMMENT ON COLUMN rule.target_value IS 'Required code, or the maximum minutes for LOCK.';
COMMENT ON COLUMN rule.unit IS 'Unit of the target value, if it has one.';

COMMENT ON TABLE review IS 'Review of one assignment against one policy version.';
COMMENT ON COLUMN review.review_id IS 'Primary key.';
COMMENT ON COLUMN review.assignment_id IS 'Assignment under review.';
COMMENT ON COLUMN review.policy_id IS 'Policy version applied.';
COMMENT ON COLUMN review.officer_id IS 'Officer responsible for the review.';
COMMENT ON COLUMN review.status IS 'Current step in the review lifecycle (ST-01 to ST-13).';
COMMENT ON COLUMN review.confirmed_at IS 'When the officer confirmed the requirements. Empty until then.';
COMMENT ON COLUMN review.revision IS 'Starts at 0 and increases by one with each committed change. Detects stale writes.';
COMMENT ON COLUMN review.created_at IS 'When the review was created.';

COMMENT ON TABLE setting IS 'Initial device value recorded for one rule. Frozen once assessed.';
COMMENT ON COLUMN setting.setting_id IS 'Primary key.';
COMMENT ON COLUMN setting.review_id IS 'Review this value was recorded for.';
COMMENT ON COLUMN setting.rule_id IS 'Rule the value is compared with.';
COMMENT ON COLUMN setting.observed_value IS 'Recorded code or whole minutes. Empty or invalid values stay unverified and never pass.';
COMMENT ON COLUMN setting.source IS 'Where IT obtained the value.';
COMMENT ON COLUMN setting.observed_at IS 'When the value was observed.';

COMMENT ON TABLE assessment IS 'One comparison run of all five controls. Earlier runs are kept.';
COMMENT ON COLUMN assessment.run_id IS 'Primary key.';
COMMENT ON COLUMN assessment.review_id IS 'Review that was assessed.';
COMMENT ON COLUMN assessment.response_id IS 'Accepted response that led to this run. Empty for the initial run.';
COMMENT ON COLUMN assessment.run_no IS 'Run number within the review, starting at 1.';
COMMENT ON COLUMN assessment.assessed_at IS 'When the run took place.';
COMMENT ON COLUMN assessment.passed_count IS 'Number of controls that passed, 0 to 5.';

COMMENT ON TABLE finding IS 'Result for one control in one run. Never changed afterwards.';
COMMENT ON COLUMN finding.finding_id IS 'Primary key.';
COMMENT ON COLUMN finding.run_id IS 'Run that produced the result.';
COMMENT ON COLUMN finding.setting_id IS 'Setting that was compared. Leads to the rule and target.';
COMMENT ON COLUMN finding.effective_value IS 'Value used in this run: the initial value or an accepted correction.';
COMMENT ON COLUMN finding.outcome IS 'PASS, GAP or UNVERIFIED.';
COMMENT ON COLUMN finding.reason IS 'Explanation of the result.';

COMMENT ON TABLE correction IS 'Request to IT covering all gaps of one run.';
COMMENT ON COLUMN correction.correction_id IS 'Primary key.';
COMMENT ON COLUMN correction.run_id IS 'Failed run. Each run has at most one request.';
COMMENT ON COLUMN correction.owner_team IS 'Responsible team. Always IT.';
COMMENT ON COLUMN correction.due_date IS 'Date the correction is due.';
COMMENT ON COLUMN correction.instructions IS 'Instructions from the officer.';
COMMENT ON COLUMN correction.status IS 'OPEN until a response is accepted, then CLOSED.';

COMMENT ON TABLE correction_item IS 'One gap included in a correction request.';
COMMENT ON COLUMN correction_item.item_id IS 'Primary key.';
COMMENT ON COLUMN correction_item.correction_id IS 'Request this item belongs to.';
COMMENT ON COLUMN correction_item.finding_id IS 'Gap to correct. Must come from the same run as the request.';
COMMENT ON COLUMN correction_item.requested_value IS 'Value IT is asked to set.';

COMMENT ON TABLE response IS 'Numbered, simulated IT response to a correction request. Every version is kept.';
COMMENT ON COLUMN response.response_id IS 'Primary key.';
COMMENT ON COLUMN response.correction_id IS 'Request being answered.';
COMMENT ON COLUMN response.version IS 'Version within the request, starting at 1.';
COMMENT ON COLUMN response.submitted_at IS 'When the response was submitted.';
COMMENT ON COLUMN response.decision IS 'PENDING, ACCEPTED or RETURNED. Final once decided.';
COMMENT ON COLUMN response.return_reason IS 'Officer''s reason. Present only for a returned response.';

COMMENT ON TABLE evidence IS 'Simulated test report for one item of a response.';
COMMENT ON COLUMN evidence.evidence_id IS 'Primary key.';
COMMENT ON COLUMN evidence.response_id IS 'Response that supplied the report.';
COMMENT ON COLUMN evidence.item_id IS 'Item the report covers. Must belong to the same correction as the response.';
COMMENT ON COLUMN evidence.device_ref IS 'Device named in the report. Compared with the assignment before acceptance.';
COMMENT ON COLUMN evidence.tester IS 'Person named as the tester.';
COMMENT ON COLUMN evidence.tested_at IS 'When the test took place.';
COMMENT ON COLUMN evidence.procedure IS 'Simulated test method.';
COMMENT ON COLUMN evidence.observed_value IS 'Code or whole minutes observed in the test.';
COMMENT ON COLUMN evidence.result IS 'Description of the test result.';
COMMENT ON COLUMN evidence.blob_key IS 'Unique private storage key. Never a URL.';

COMMENT ON TABLE evidence_review IS 'Officer''s review mark on a report. No row means the report has not been opened.';
COMMENT ON COLUMN evidence_review.evidence_id IS 'Report being reviewed. Primary key.';
COMMENT ON COLUMN evidence_review.officer_id IS 'Officer who opened the report.';
COMMENT ON COLUMN evidence_review.opened_at IS 'When the officer opened the report.';
COMMENT ON COLUMN evidence_review.reviewed_at IS 'When the officer marked it reviewed. Empty until then.';

COMMENT ON TABLE approval IS 'Final sign-off of a review. At most one per review.';
COMMENT ON COLUMN approval.review_id IS 'Approved review. Primary key.';
COMMENT ON COLUMN approval.run_id IS 'Passing run that was approved. Must belong to the same review.';
COMMENT ON COLUMN approval.officer_id IS 'Officer who approved.';
COMMENT ON COLUMN approval.approved_at IS 'When the approval was given.';

COMMENT ON TABLE audit_event IS 'Append-only history of actions on a review.';
COMMENT ON COLUMN audit_event.event_id IS 'Primary key.';
COMMENT ON COLUMN audit_event.review_id IS 'Review the action applies to.';
COMMENT ON COLUMN audit_event.officer_id IS 'Officer involved. Required when the actor is an officer.';
COMMENT ON COLUMN audit_event.actor_type IS 'OFFICER, SYSTEM or SIMULATED_IT.';
COMMENT ON COLUMN audit_event.action IS 'Action code, such as RUN_SAVED or APPROVED.';
COMMENT ON COLUMN audit_event.occurred_at IS 'When the action took place.';
COMMENT ON COLUMN audit_event.outcome IS 'Result of the action.';
COMMENT ON COLUMN audit_event.detail IS 'Further details without secrets or report contents.';
