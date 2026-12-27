-- English and Japanese display names for officers, employees and projects.
-- employee_name stays the primary employee name. project_ref stays an identifier, because it is part of
-- the unique keys and links an assignment to its policy.
-- All columns are optional, so existing rows stay valid. The application falls back to the name it has.
-- No grants are needed: the runtime account already has SELECT on both tables and may not change them.

ALTER TABLE officer
    ADD COLUMN officer_name    VARCHAR(120),
    ADD COLUMN officer_name_ja VARCHAR(120),
    ADD CONSTRAINT ck_officer_name CHECK (btrim(officer_name) <> ''),
    ADD CONSTRAINT ck_officer_name_ja CHECK (btrim(officer_name_ja) <> '');

ALTER TABLE assignment
    ADD COLUMN employee_name_ja VARCHAR(120),
    ADD COLUMN project_name     VARCHAR(120),
    ADD COLUMN project_name_ja  VARCHAR(120),
    ADD CONSTRAINT ck_assignment_employee_name_ja CHECK (btrim(employee_name_ja) <> ''),
    ADD CONSTRAINT ck_assignment_project_name CHECK (btrim(project_name) <> ''),
    ADD CONSTRAINT ck_assignment_project_name_ja CHECK (btrim(project_name_ja) <> '');

COMMENT ON COLUMN officer.officer_name IS 'Officer name for display in English.';
COMMENT ON COLUMN officer.officer_name_ja IS 'Officer name for display in Japanese.';
COMMENT ON COLUMN assignment.employee_name IS 'Employee name for display in English.';
COMMENT ON COLUMN assignment.employee_name_ja IS 'Employee name for display in Japanese.';
COMMENT ON COLUMN assignment.project_name IS 'Project name for display in English.';
COMMENT ON COLUMN assignment.project_name_ja IS 'Project name for display in Japanese.';
