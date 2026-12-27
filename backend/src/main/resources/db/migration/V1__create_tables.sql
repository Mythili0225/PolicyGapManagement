-- The 15 tables of the Detailed Design, sheets 09_Columns and 10_SQL.
-- No foreign key cascades: history is never removed as a side effect.

CREATE TABLE officer (
    officer_id    BIGINT GENERATED ALWAYS AS IDENTITY,
    login_name    VARCHAR(80)  NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(32)  NOT NULL,
    active        BOOLEAN      NOT NULL,
    CONSTRAINT pk_officer PRIMARY KEY (officer_id),
    CONSTRAINT uq_officer_login_name UNIQUE (login_name),
    CONSTRAINT ck_officer_role CHECK (role = 'SECURITY_OFFICER')
);

CREATE TABLE assignment (
    assignment_id BIGINT GENERATED ALWAYS AS IDENTITY,
    employee_ref  VARCHAR(40)  NOT NULL,
    employee_name VARCHAR(120) NOT NULL,
    device_ref    VARCHAR(40)  NOT NULL,
    client_ref    VARCHAR(40)  NOT NULL,
    project_ref   VARCHAR(40)  NOT NULL,
    start_date    DATE         NOT NULL,
    end_date      DATE,
    CONSTRAINT pk_assignment PRIMARY KEY (assignment_id),
    CONSTRAINT uq_assignment_snapshot UNIQUE (employee_ref, project_ref, client_ref, device_ref, start_date),
    CONSTRAINT ck_assignment_dates CHECK (end_date >= start_date)
);

CREATE TABLE policy (
    policy_id      BIGINT GENERATED ALWAYS AS IDENTITY,
    client_ref     VARCHAR(40) NOT NULL,
    project_ref    VARCHAR(40) NOT NULL,
    version        VARCHAR(40) NOT NULL,
    effective_date DATE        NOT NULL,
    CONSTRAINT pk_policy PRIMARY KEY (policy_id),
    CONSTRAINT uq_policy_version UNIQUE (client_ref, project_ref, version),
    CONSTRAINT ck_policy_version CHECK (btrim(version) <> '')
);

CREATE TABLE rule (
    rule_id      BIGINT GENERATED ALWAYS AS IDENTITY,
    policy_id    BIGINT       NOT NULL,
    control_code VARCHAR(16)  NOT NULL,
    clause       VARCHAR(200) NOT NULL,
    operator     VARCHAR(8)   NOT NULL,
    target_value VARCHAR(32)  NOT NULL,
    unit         VARCHAR(16),
    CONSTRAINT pk_rule PRIMARY KEY (rule_id),
    CONSTRAINT uq_rule_control UNIQUE (policy_id, control_code),
    CONSTRAINT fk_rule_policy FOREIGN KEY (policy_id) REFERENCES policy (policy_id),
    CONSTRAINT ck_rule_clause CHECK (btrim(clause) <> ''),
    CONSTRAINT ck_rule_control_code CHECK (control_code IN ('USB', 'MAIL', 'LOCK', 'DISK', 'FIREWALL')),
    CONSTRAINT ck_rule_target CHECK (
        CASE control_code
            WHEN 'LOCK' THEN operator = 'LTE' AND target_value ~ '^[1-9][0-9]*$'
            WHEN 'USB' THEN operator = 'EQ' AND target_value IN ('ALLOWED', 'BLOCKED')
            WHEN 'MAIL' THEN operator = 'EQ' AND target_value IN ('ALLOWED', 'BLOCKED')
            ELSE operator = 'EQ' AND target_value IN ('ENABLED', 'DISABLED')
        END)
);

CREATE TABLE review (
    review_id     BIGINT GENERATED ALWAYS AS IDENTITY,
    assignment_id BIGINT         NOT NULL,
    policy_id     BIGINT         NOT NULL,
    officer_id    BIGINT         NOT NULL,
    status        VARCHAR(32)    NOT NULL,
    confirmed_at  TIMESTAMPTZ(3),
    revision      BIGINT         NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ(3) NOT NULL,
    CONSTRAINT pk_review PRIMARY KEY (review_id),
    CONSTRAINT uq_review_assignment_policy UNIQUE (assignment_id, policy_id),
    CONSTRAINT fk_review_assignment FOREIGN KEY (assignment_id) REFERENCES assignment (assignment_id),
    CONSTRAINT fk_review_policy FOREIGN KEY (policy_id) REFERENCES policy (policy_id),
    CONSTRAINT fk_review_officer FOREIGN KEY (officer_id) REFERENCES officer (officer_id),
    CONSTRAINT ck_review_status CHECK (status IN (
        'REVIEW_REQUIREMENTS', 'READY_TO_ASSESS', 'EVIDENCE_NEEDED', 'GAPS_FOUND',
        'IN_PROGRESS', 'REVIEW_EVIDENCE', 'READY_FOR_APPROVAL', 'APPROVED')),
    CONSTRAINT ck_review_confirmed CHECK ((status = 'REVIEW_REQUIREMENTS') = (confirmed_at IS NULL)),
    CONSTRAINT ck_review_revision CHECK (revision >= 0)
);

CREATE TABLE setting (
    setting_id     BIGINT GENERATED ALWAYS AS IDENTITY,
    review_id      BIGINT NOT NULL,
    rule_id        BIGINT NOT NULL,
    observed_value VARCHAR(64),
    source         VARCHAR(120),
    observed_at    TIMESTAMPTZ(3),
    CONSTRAINT pk_setting PRIMARY KEY (setting_id),
    CONSTRAINT uq_setting_rule UNIQUE (review_id, rule_id),
    CONSTRAINT fk_setting_review FOREIGN KEY (review_id) REFERENCES review (review_id),
    CONSTRAINT fk_setting_rule FOREIGN KEY (rule_id) REFERENCES rule (rule_id)
);

-- assessment, correction and response refer to each other in a circle.
-- The foreign key on response_id is added at the end of this file.
CREATE TABLE assessment (
    run_id       BIGINT GENERATED ALWAYS AS IDENTITY,
    review_id    BIGINT         NOT NULL,
    response_id  BIGINT,
    run_no       INT            NOT NULL,
    assessed_at  TIMESTAMPTZ(3) NOT NULL,
    passed_count INT            NOT NULL,
    CONSTRAINT pk_assessment PRIMARY KEY (run_id),
    CONSTRAINT uq_assessment_run_no UNIQUE (review_id, run_no),
    -- Target of fk_approval_run.
    CONSTRAINT uq_assessment_review_run UNIQUE (review_id, run_id),
    CONSTRAINT fk_assessment_review FOREIGN KEY (review_id) REFERENCES review (review_id),
    CONSTRAINT ck_assessment_run_no CHECK (run_no >= 1),
    CONSTRAINT ck_assessment_passed_count CHECK (passed_count BETWEEN 0 AND 5)
);

CREATE TABLE finding (
    finding_id      BIGINT GENERATED ALWAYS AS IDENTITY,
    run_id          BIGINT      NOT NULL,
    setting_id      BIGINT      NOT NULL,
    effective_value VARCHAR(64) NOT NULL,
    outcome         VARCHAR(16) NOT NULL,
    reason          VARCHAR(200),
    CONSTRAINT pk_finding PRIMARY KEY (finding_id),
    CONSTRAINT uq_finding_setting UNIQUE (run_id, setting_id),
    CONSTRAINT fk_finding_run FOREIGN KEY (run_id) REFERENCES assessment (run_id),
    CONSTRAINT fk_finding_setting FOREIGN KEY (setting_id) REFERENCES setting (setting_id),
    CONSTRAINT ck_finding_outcome CHECK (outcome IN ('PASS', 'GAP', 'UNVERIFIED'))
);

CREATE TABLE correction (
    correction_id BIGINT GENERATED ALWAYS AS IDENTITY,
    run_id        BIGINT        NOT NULL,
    owner_team    VARCHAR(40)   NOT NULL,
    due_date      DATE          NOT NULL,
    instructions  VARCHAR(1000) NOT NULL,
    status        VARCHAR(20)   NOT NULL,
    CONSTRAINT pk_correction PRIMARY KEY (correction_id),
    CONSTRAINT uq_correction_run UNIQUE (run_id),
    CONSTRAINT fk_correction_run FOREIGN KEY (run_id) REFERENCES assessment (run_id),
    CONSTRAINT ck_correction_owner_team CHECK (owner_team = 'IT'),
    CONSTRAINT ck_correction_instructions CHECK (btrim(instructions) <> ''),
    CONSTRAINT ck_correction_status CHECK (status IN ('OPEN', 'CLOSED'))
);

CREATE TABLE correction_item (
    item_id         BIGINT GENERATED ALWAYS AS IDENTITY,
    correction_id   BIGINT      NOT NULL,
    finding_id      BIGINT      NOT NULL,
    requested_value VARCHAR(32) NOT NULL,
    CONSTRAINT pk_correction_item PRIMARY KEY (item_id),
    CONSTRAINT uq_correction_item_finding UNIQUE (correction_id, finding_id),
    CONSTRAINT fk_correction_item_correction FOREIGN KEY (correction_id) REFERENCES correction (correction_id),
    CONSTRAINT fk_correction_item_finding FOREIGN KEY (finding_id) REFERENCES finding (finding_id)
);

CREATE TABLE response (
    response_id   BIGINT GENERATED ALWAYS AS IDENTITY,
    correction_id BIGINT         NOT NULL,
    version       INT            NOT NULL,
    submitted_at  TIMESTAMPTZ(3) NOT NULL,
    decision      VARCHAR(16)    NOT NULL,
    return_reason VARCHAR(500),
    CONSTRAINT pk_response PRIMARY KEY (response_id),
    CONSTRAINT uq_response_version UNIQUE (correction_id, version),
    CONSTRAINT fk_response_correction FOREIGN KEY (correction_id) REFERENCES correction (correction_id),
    CONSTRAINT ck_response_version CHECK (version >= 1),
    CONSTRAINT ck_response_decision CHECK (decision IN ('PENDING', 'ACCEPTED', 'RETURNED')),
    CONSTRAINT ck_response_return_reason CHECK (
        CASE WHEN decision = 'RETURNED' THEN btrim(coalesce(return_reason, '')) <> ''
             ELSE return_reason IS NULL END)
);

CREATE TABLE evidence (
    evidence_id    BIGINT GENERATED ALWAYS AS IDENTITY,
    response_id    BIGINT         NOT NULL,
    item_id        BIGINT         NOT NULL,
    device_ref     VARCHAR(40)    NOT NULL,
    tester         VARCHAR(120)   NOT NULL,
    tested_at      TIMESTAMPTZ(3) NOT NULL,
    procedure      VARCHAR(500)   NOT NULL,
    observed_value VARCHAR(64)    NOT NULL,
    result         VARCHAR(300)   NOT NULL,
    blob_key       VARCHAR(400)   NOT NULL,
    CONSTRAINT pk_evidence PRIMARY KEY (evidence_id),
    CONSTRAINT uq_evidence_item UNIQUE (response_id, item_id),
    CONSTRAINT uq_evidence_blob_key UNIQUE (blob_key),
    CONSTRAINT fk_evidence_response FOREIGN KEY (response_id) REFERENCES response (response_id),
    CONSTRAINT fk_evidence_item FOREIGN KEY (item_id) REFERENCES correction_item (item_id),
    CONSTRAINT ck_evidence_blob_key CHECK (blob_key NOT LIKE '%://%')
);

CREATE TABLE evidence_review (
    evidence_id BIGINT         NOT NULL,
    officer_id  BIGINT         NOT NULL,
    opened_at   TIMESTAMPTZ(3) NOT NULL,
    reviewed_at TIMESTAMPTZ(3),
    CONSTRAINT pk_evidence_review PRIMARY KEY (evidence_id),
    CONSTRAINT fk_evidence_review_evidence FOREIGN KEY (evidence_id) REFERENCES evidence (evidence_id),
    CONSTRAINT fk_evidence_review_officer FOREIGN KEY (officer_id) REFERENCES officer (officer_id),
    CONSTRAINT ck_evidence_review_order CHECK (reviewed_at >= opened_at)
);

CREATE TABLE approval (
    review_id   BIGINT         NOT NULL,
    run_id      BIGINT         NOT NULL,
    officer_id  BIGINT         NOT NULL,
    approved_at TIMESTAMPTZ(3) NOT NULL,
    CONSTRAINT pk_approval PRIMARY KEY (review_id),
    CONSTRAINT uq_approval_run UNIQUE (run_id),
    CONSTRAINT fk_approval_review FOREIGN KEY (review_id) REFERENCES review (review_id),
    -- Both columns, so the approved run must belong to the approved review.
    CONSTRAINT fk_approval_run FOREIGN KEY (review_id, run_id) REFERENCES assessment (review_id, run_id),
    CONSTRAINT fk_approval_officer FOREIGN KEY (officer_id) REFERENCES officer (officer_id)
);

CREATE TABLE audit_event (
    event_id    BIGINT GENERATED ALWAYS AS IDENTITY,
    review_id   BIGINT         NOT NULL,
    officer_id  BIGINT,
    actor_type  VARCHAR(24)    NOT NULL,
    action      VARCHAR(48)    NOT NULL,
    occurred_at TIMESTAMPTZ(3) NOT NULL,
    outcome     VARCHAR(24)    NOT NULL,
    detail      VARCHAR(1500),
    CONSTRAINT pk_audit_event PRIMARY KEY (event_id),
    CONSTRAINT fk_audit_event_review FOREIGN KEY (review_id) REFERENCES review (review_id),
    CONSTRAINT fk_audit_event_officer FOREIGN KEY (officer_id) REFERENCES officer (officer_id),
    CONSTRAINT ck_audit_event_actor_type CHECK (actor_type IN ('OFFICER', 'SYSTEM', 'SIMULATED_IT')),
    CONSTRAINT ck_audit_event_officer CHECK (actor_type <> 'OFFICER' OR officer_id IS NOT NULL)
);

ALTER TABLE assessment
    ADD CONSTRAINT fk_assessment_response FOREIGN KEY (response_id) REFERENCES response (response_id);
