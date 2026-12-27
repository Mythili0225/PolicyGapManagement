-- Enforces three rules in the database: a confirmation is final, a saved assessment is complete,
-- and an approval rests on the latest passing assessment with accepted evidence.
-- Rejections raise check_violation (23514). No table, column or permission changes.
--
-- The locks below rely on READ COMMITTED, the PostgreSQL default: after waiting, the next query
-- sees what the other transaction committed.

-- 1. Confirmation -------------------------------------------------------------------------------

CREATE FUNCTION protect_confirmation() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF OLD.confirmed_at IS NOT NULL AND NEW.confirmed_at IS DISTINCT FROM OLD.confirmed_at THEN
        RAISE EXCEPTION 'A confirmation cannot be changed or withdrawn' USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.confirmed_at IS NULL AND NEW.confirmed_at IS NOT NULL THEN
        -- Shared with reject_confirmed_policy_change, so confirming and editing take turns.
        PERFORM pg_advisory_xact_lock(hashtextextended('policy', NEW.policy_id));
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER tr_review_confirmation BEFORE INSERT OR UPDATE OF confirmed_at ON review
    FOR EACH ROW EXECUTE FUNCTION protect_confirmation();

CREATE OR REPLACE FUNCTION reject_confirmed_policy_change() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
DECLARE
    affected BIGINT;
BEGIN
    FOR affected IN
        SELECT DISTINCT id FROM unnest(ARRAY[OLD.policy_id, NEW.policy_id]) AS id WHERE id IS NOT NULL ORDER BY id
    LOOP
        PERFORM pg_advisory_xact_lock(hashtextextended('policy', affected));
        IF EXISTS (SELECT 1 FROM review WHERE policy_id = affected AND confirmed_at IS NOT NULL) THEN
            RAISE EXCEPTION 'A confirmed policy version cannot change' USING ERRCODE = 'check_violation';
        END IF;
    END LOOP;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END $$;

-- Adding or removing a rule changes the policy too.
DROP TRIGGER tr_rule_frozen ON rule;
CREATE TRIGGER tr_rule_frozen BEFORE INSERT OR UPDATE OR DELETE ON rule
    FOR EACH ROW EXECUTE FUNCTION reject_confirmed_policy_change();

-- 2. Assessment ---------------------------------------------------------------------------------

CREATE FUNCTION is_valid_observation(control VARCHAR, observed VARCHAR) RETURNS boolean
    LANGUAGE sql IMMUTABLE AS $$
    SELECT coalesce(CASE control
        WHEN 'LOCK' THEN observed ~ '^[1-9][0-9]*$'
        WHEN 'USB' THEN observed IN ('ALLOWED', 'BLOCKED')
        WHEN 'MAIL' THEN observed IN ('ALLOWED', 'BLOCKED')
        WHEN 'DISK' THEN observed IN ('ENABLED', 'DISABLED')
        WHEN 'FIREWALL' THEN observed IN ('ENABLED', 'DISABLED')
    END, false)
$$;

-- Returns why a run is not a valid completed assessment, or NULL if it is.
CREATE FUNCTION assessment_problem(checked_run BIGINT) RETURNS text
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
DECLARE
    found RECORD;
BEGIN
    SELECT a.passed_count, v.confirmed_at,
           count(DISTINCT r.control_code) AS controls,
           count(f.finding_id) AS findings,
           count(*) FILTER (WHERE coalesce(btrim(s.source), '') = '') AS no_source,
           count(*) FILTER (WHERE s.observed_at IS NULL) AS no_date,
           count(*) FILTER (WHERE NOT is_valid_observation(r.control_code, s.observed_value)
                               OR NOT is_valid_observation(r.control_code, f.effective_value)) AS invalid,
           count(*) FILTER (WHERE f.outcome = 'UNVERIFIED') AS unverified,
           count(*) FILTER (WHERE f.outcome = 'PASS') AS passed
    INTO found
    FROM assessment a
    JOIN review v ON v.review_id = a.review_id
    LEFT JOIN finding f ON f.run_id = a.run_id
    LEFT JOIN setting s ON s.setting_id = f.setting_id
    LEFT JOIN rule r ON r.rule_id = s.rule_id
    WHERE a.run_id = checked_run
    GROUP BY a.run_id, v.review_id;

    RETURN CASE
        WHEN found.confirmed_at IS NULL THEN 'The requirements are not confirmed'
        WHEN found.controls <> 5 OR found.findings <> 5 THEN 'A run needs one finding for each of the five controls'
        WHEN found.no_source > 0 THEN 'A setting has no source'
        WHEN found.no_date > 0 THEN 'A setting has no observation date'
        WHEN found.invalid > 0 THEN 'A setting or finding has a missing or invalid value'
        WHEN found.unverified > 0 THEN 'A completed run cannot contain UNVERIFIED findings'
        WHEN found.passed <> found.passed_count THEN 'passed_count does not match the findings'
    END;
END $$;

CREATE FUNCTION check_assessment_complete() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
DECLARE
    problem TEXT;
BEGIN
    -- Shared with check_approval, so a new run and an approval take turns.
    PERFORM 1 FROM review WHERE review_id = NEW.review_id FOR NO KEY UPDATE;
    problem := assessment_problem(NEW.run_id);
    -- An existing approval must still hold with this run in place.
    IF problem IS NULL AND EXISTS (SELECT 1 FROM approval WHERE review_id = NEW.review_id)
       AND approval_problem(NEW.review_id) IS NOT NULL THEN
        problem := 'An approved review cannot be assessed again';
    END IF;
    IF problem IS NOT NULL THEN
        RAISE EXCEPTION 'Assessment rejected: %', problem USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

-- Deferred to commit, because a run is inserted before its findings.
CREATE CONSTRAINT TRIGGER tr_assessment_complete AFTER INSERT ON assessment
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_assessment_complete();

-- 3. Approval -----------------------------------------------------------------------------------

-- Returns why a review's approval is not justified, or NULL if it is.
CREATE FUNCTION approval_problem(checked_review BIGINT) RETURNS text
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
DECLARE
    approved assessment%ROWTYPE;
    previous_run BIGINT;
BEGIN
    SELECT a.* INTO approved
    FROM approval p JOIN assessment a ON a.run_id = p.run_id
    WHERE p.review_id = checked_review;

    IF EXISTS (SELECT 1 FROM assessment WHERE review_id = checked_review AND run_no > approved.run_no) THEN
        RETURN 'A newer assessment exists';
    END IF;

    IF (SELECT count(*) FROM finding WHERE run_id = approved.run_id AND outcome = 'PASS') <> 5 THEN
        RETURN 'All five controls must pass';
    END IF;

    SELECT run_id INTO previous_run FROM assessment
    WHERE review_id = checked_review AND run_no < approved.run_no
    ORDER BY run_no DESC LIMIT 1;

    IF previous_run IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM response p JOIN correction c ON c.correction_id = p.correction_id
        WHERE p.response_id = approved.response_id AND p.decision = 'ACCEPTED' AND c.run_id = previous_run) THEN
        RETURN 'The assessment does not follow from an accepted response';
    END IF;

    -- Every gap ever found needs a closed correction with reviewed evidence for the assigned device.
    IF EXISTS (
        SELECT 1
        FROM assessment a
        JOIN finding f ON f.run_id = a.run_id AND f.outcome <> 'PASS'
        JOIN review v ON v.review_id = a.review_id
        JOIN assignment g ON g.assignment_id = v.assignment_id
        WHERE a.review_id = checked_review AND NOT EXISTS (
            SELECT 1
            FROM correction_item i
            JOIN correction c ON c.correction_id = i.correction_id AND c.status = 'CLOSED'
            JOIN response p ON p.correction_id = c.correction_id AND p.decision = 'ACCEPTED'
            JOIN evidence e ON e.response_id = p.response_id AND e.item_id = i.item_id
            JOIN evidence_review m ON m.evidence_id = e.evidence_id AND m.reviewed_at IS NOT NULL
            WHERE i.finding_id = f.finding_id AND e.device_ref = g.device_ref)) THEN
        RETURN 'A corrected gap has no accepted and reviewed evidence for this device';
    END IF;

    RETURN NULL;
END $$;

CREATE FUNCTION check_approval() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
DECLARE
    problem TEXT;
BEGIN
    PERFORM 1 FROM review WHERE review_id = NEW.review_id FOR NO KEY UPDATE;
    problem := approval_problem(NEW.review_id);
    IF problem IS NOT NULL THEN
        RAISE EXCEPTION 'Approval rejected: %', problem USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER tr_approval_justified AFTER INSERT OR UPDATE ON approval
    FOR EACH ROW EXECUTE FUNCTION check_approval();

COMMENT ON COLUMN finding.outcome IS
    'PASS or GAP. UNVERIFIED is a known result, but a completed run cannot contain it.';

-- 4. Existing records ---------------------------------------------------------------------------
-- Triggers do not look at rows that are already stored. Stop here, changing nothing, if any break the rules.

DO $$
DECLARE
    problems TEXT;
BEGIN
    SELECT string_agg(line, '; ') INTO problems FROM (
        SELECT format('run %s: %s', run_id, assessment_problem(run_id)) AS line
        FROM assessment WHERE assessment_problem(run_id) IS NOT NULL
        UNION ALL
        SELECT format('approval of review %s: %s', review_id, approval_problem(review_id))
        FROM approval WHERE approval_problem(review_id) IS NOT NULL
    ) AS found;
    IF problems IS NOT NULL THEN
        RAISE EXCEPTION 'Existing records break the new rules. %', problems USING ERRCODE = 'check_violation';
    END IF;
END $$;
