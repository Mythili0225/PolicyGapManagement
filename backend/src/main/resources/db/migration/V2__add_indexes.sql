-- Read patterns from the Detailed Design, sheet 10_SQL.
CREATE INDEX ix_review_officer_status ON review (officer_id, status);
CREATE INDEX ix_audit_event_history ON audit_event (review_id, occurred_at DESC, event_id DESC);

-- Foreign keys that no primary key, unique constraint or index above already covers.
CREATE INDEX ix_review_policy ON review (policy_id);
CREATE INDEX ix_setting_rule ON setting (rule_id);
CREATE INDEX ix_assessment_response ON assessment (response_id);
CREATE INDEX ix_finding_setting ON finding (setting_id);
CREATE INDEX ix_correction_item_finding ON correction_item (finding_id);
CREATE INDEX ix_evidence_item ON evidence (item_id);
CREATE INDEX ix_evidence_review_officer ON evidence_review (officer_id);
CREATE INDEX ix_approval_officer ON approval (officer_id);
CREATE INDEX ix_audit_event_officer ON audit_event (officer_id);
