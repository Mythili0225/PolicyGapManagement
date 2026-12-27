-- Rights of the runtime account. The name comes from spring.flyway.placeholders.runtime_account.
-- It can delete nothing, and it can update only the columns listed here.
-- Identity columns need no separate sequence rights.

GRANT SELECT ON
    officer, assignment, policy, rule, review, setting, assessment, finding, correction,
    correction_item, response, evidence, evidence_review, approval, audit_event
    TO "${runtime_account}";

-- Officers, assignments, policies and reviews are preloaded, so the application cannot add them.
GRANT INSERT ON
    setting, assessment, finding, correction, correction_item, response, evidence,
    evidence_review, approval, audit_event
    TO "${runtime_account}";

-- Requirements can be corrected until the officer confirms them.
GRANT UPDATE (clause, operator, target_value, unit) ON rule TO "${runtime_account}";
GRANT UPDATE (status, confirmed_at, revision) ON review TO "${runtime_account}";
-- A draft can be completed until the first assessment.
GRANT UPDATE (observed_value, source, observed_at) ON setting TO "${runtime_account}";
GRANT UPDATE (status) ON correction TO "${runtime_account}";
GRANT UPDATE (decision, return_reason) ON response TO "${runtime_account}";
GRANT UPDATE (reviewed_at) ON evidence_review TO "${runtime_account}";
