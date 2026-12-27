-- Rules that span tables, which foreign keys and CHECK constraints cannot express with the
-- designed columns. All raise check_violation (23514), like a failed CHECK constraint.

-- 1. Related rows must belong to the same review.
-- These run AFTER the row change, so a missing parent is still reported as a foreign key violation.

CREATE FUNCTION check_review_policy() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM assignment a
        JOIN policy p ON p.client_ref = a.client_ref AND p.project_ref = a.project_ref
        WHERE a.assignment_id = NEW.assignment_id AND p.policy_id = NEW.policy_id) THEN
        RAISE EXCEPTION 'The policy is for another client or project' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER tr_review_policy AFTER INSERT OR UPDATE OF assignment_id, policy_id ON review
    FOR EACH ROW EXECUTE FUNCTION check_review_policy();

CREATE FUNCTION check_setting_rule() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM review v
        JOIN rule r ON r.policy_id = v.policy_id
        WHERE v.review_id = NEW.review_id AND r.rule_id = NEW.rule_id) THEN
        RAISE EXCEPTION 'The rule is not part of the policy under review' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER tr_setting_rule AFTER INSERT OR UPDATE OF review_id, rule_id ON setting
    FOR EACH ROW EXECUTE FUNCTION check_setting_rule();

CREATE FUNCTION check_assessment_response() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF NEW.response_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM response p
        JOIN correction c ON c.correction_id = p.correction_id
        JOIN assessment a ON a.run_id = c.run_id
        WHERE p.response_id = NEW.response_id AND a.review_id = NEW.review_id) THEN
        RAISE EXCEPTION 'The response belongs to another review' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER tr_assessment_response AFTER INSERT OR UPDATE OF review_id, response_id ON assessment
    FOR EACH ROW EXECUTE FUNCTION check_assessment_response();

CREATE FUNCTION check_finding_setting() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM assessment a
        JOIN setting s ON s.review_id = a.review_id
        WHERE a.run_id = NEW.run_id AND s.setting_id = NEW.setting_id) THEN
        RAISE EXCEPTION 'The setting belongs to another review' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER tr_finding_setting AFTER INSERT OR UPDATE OF run_id, setting_id ON finding
    FOR EACH ROW EXECUTE FUNCTION check_finding_setting();

CREATE FUNCTION check_correction_item_finding() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM correction c
        JOIN finding f ON f.run_id = c.run_id
        WHERE c.correction_id = NEW.correction_id AND f.finding_id = NEW.finding_id
          AND f.outcome = 'GAP') THEN
        RAISE EXCEPTION 'The finding is not a gap from the corrected run' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER tr_correction_item_finding AFTER INSERT OR UPDATE OF correction_id, finding_id ON correction_item
    FOR EACH ROW EXECUTE FUNCTION check_correction_item_finding();

CREATE FUNCTION check_evidence_item() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM response p
        JOIN correction_item i ON i.correction_id = p.correction_id
        WHERE p.response_id = NEW.response_id AND i.item_id = NEW.item_id) THEN
        RAISE EXCEPTION 'The item belongs to another correction' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER tr_evidence_item AFTER INSERT OR UPDATE OF response_id, item_id ON evidence
    FOR EACH ROW EXECUTE FUNCTION check_evidence_item();

-- 2. Rows that become history can no longer change.

CREATE FUNCTION reject_confirmed_policy_change() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM review WHERE policy_id = OLD.policy_id AND confirmed_at IS NOT NULL) THEN
        RAISE EXCEPTION 'A confirmed policy version cannot change' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER tr_policy_frozen BEFORE UPDATE ON policy
    FOR EACH ROW EXECUTE FUNCTION reject_confirmed_policy_change();
CREATE TRIGGER tr_rule_frozen BEFORE UPDATE ON rule
    FOR EACH ROW EXECUTE FUNCTION reject_confirmed_policy_change();

CREATE FUNCTION reject_assessed_setting_change() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM finding WHERE setting_id = OLD.setting_id) THEN
        RAISE EXCEPTION 'Initial settings cannot change after an assessment' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER tr_setting_frozen BEFORE UPDATE ON setting
    FOR EACH ROW EXECUTE FUNCTION reject_assessed_setting_change();

CREATE FUNCTION reject_decided_response_change() RETURNS trigger
    LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF OLD.decision <> 'PENDING' THEN
        RAISE EXCEPTION 'An accepted or returned response cannot change' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER tr_response_frozen BEFORE UPDATE ON response
    FOR EACH ROW EXECUTE FUNCTION reject_decided_response_change();
