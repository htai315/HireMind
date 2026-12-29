-- Each chain has one root, one tail and at most one open application.
CREATE UNIQUE INDEX application_root ON applications(candidate_id,job_id) WHERE previous_id IS NULL;

CREATE TABLE application_notes (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), application_id uuid NOT NULL REFERENCES applications,
    author_id uuid NOT NULL REFERENCES users, reason_code text, body text,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), rev bigint NOT NULL DEFAULT 1,
    CHECK(reason_code IS NOT NULL OR body IS NOT NULL),
    CHECK(reason_code IN ('SKILL_MISMATCH','EXPERIENCE_MISMATCH','SALARY_MISMATCH','LOCATION_MISMATCH',
        'INTERVIEW_RESULT','POSITION_FILLED','POSITION_CANCELLED','OTHER'))
);
CREATE INDEX ON application_notes(application_id,created_at);

CREATE TABLE job_change_acknowledgements (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), application_id uuid NOT NULL, job_id uuid NOT NULL,
    from_version_id uuid NOT NULL, proposed_version_id uuid NOT NULL, actor_id uuid REFERENCES users,
    seq integer NOT NULL, state text NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','ACCEPTED','DECLINED','SUPERSEDED')),
    responded_at timestamptz, created_at timestamptz NOT NULL DEFAULT clock_timestamp(), rev bigint NOT NULL DEFAULT 1,
    UNIQUE(application_id,seq), UNIQUE(application_id,proposed_version_id), CHECK(from_version_id<>proposed_version_id),
    CHECK(state NOT IN ('ACCEPTED','DECLINED') OR (actor_id IS NOT NULL AND responded_at IS NOT NULL)),
    FOREIGN KEY(application_id,job_id) REFERENCES applications(id,job_id),
    FOREIGN KEY(from_version_id,job_id) REFERENCES job_versions(id,job_id),
    FOREIGN KEY(proposed_version_id,job_id) REFERENCES job_versions(id,job_id)
);
CREATE UNIQUE INDEX ON job_change_acknowledgements(application_id) WHERE state='PENDING';

CREATE TABLE document_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), application_id uuid NOT NULL REFERENCES applications,
    requester_id uuid NOT NULL REFERENCES users, purpose text NOT NULL, document_type text NOT NULL,
    due_at timestamptz NOT NULL, responded_at timestamptz, response_link text,
    state text NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','SUBMITTED','DECLINED','EXPIRED','CANCELLED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), rev bigint NOT NULL DEFAULT 1,
    CHECK(due_at>created_at)
);
CREATE INDEX ON document_requests(application_id,created_at);
CREATE INDEX ON document_requests(due_at) WHERE state='PENDING';
CREATE TABLE document_attachments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), request_id uuid NOT NULL REFERENCES document_requests,
    file_id uuid NOT NULL UNIQUE REFERENCES files, slot integer NOT NULL CHECK(slot BETWEEN 1 AND 3),
    original_name text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),rev bigint NOT NULL DEFAULT 1,
    UNIQUE(request_id,slot)
);

CREATE FUNCTION effective_jd(p_application uuid) RETURNS uuid LANGUAGE sql STABLE AS $$
    SELECT coalesce((SELECT proposed_version_id FROM job_change_acknowledgements
        WHERE application_id=a.id AND state='ACCEPTED' ORDER BY seq DESC LIMIT 1),a.submitted_version_id)
    FROM applications a WHERE a.id=p_application
$$;

-- Consent always names the exact CV and the terms on which the applicant agreed.
ALTER TABLE applications ADD UNIQUE(id,candidate_id,resume_version_id);
ALTER TABLE consent_grants DROP CONSTRAINT consent_grants_application_id_candidate_id_resume_version__fkey,
    ADD FOREIGN KEY(application_id,candidate_id,resume_version_id) REFERENCES applications(id,candidate_id,resume_version_id),
    ADD FOREIGN KEY(job_version_id) REFERENCES job_versions;
CREATE FUNCTION grant_for_effective_jd() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.application_id IS NOT NULL AND NEW.revoked_at IS NULL THEN
        PERFORM id FROM applications WHERE id=NEW.application_id AND closed_at IS NULL FOR UPDATE;
        IF NOT FOUND OR NEW.job_version_id IS DISTINCT FROM effective_jd(NEW.application_id)
        THEN RAISE EXCEPTION 'Inactive application or terms'; END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_application_consent BEFORE INSERT OR UPDATE ON consent_grants
    FOR EACH ROW EXECUTE FUNCTION grant_for_effective_jd();

-- Use the structured terms. Wording-only edits do not force a new decision.
CREATE VIEW jd_terms AS SELECT id,position,
    jsonb_build_array(level,employment,experience,work_mode,onsite_frequency,timezone,relocation,flexible,
        office,allowed,kind,basis,period,floor_vnd,ceiling_vnd,mandatory,benefits) AS terms
FROM jd_content;
CREATE FUNCTION propose_changed_terms() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE proposed jd_terms%ROWTYPE; old_terms jd_terms%ROWTYPE;
BEGIN
    SELECT * INTO proposed FROM jd_terms WHERE id=NEW.current_version_id;
    SELECT * INTO old_terms FROM jd_terms WHERE id=OLD.current_version_id;
    IF proposed.position IS DISTINCT FROM old_terms.position THEN RAISE EXCEPTION 'Different position requires new posting'; END IF;
    IF proposed.terms IS NOT DISTINCT FROM old_terms.terms THEN RETURN NEW; END IF;
    UPDATE job_change_acknowledgements SET state='SUPERSEDED',rev=rev+1 WHERE job_id=NEW.id AND state='PENDING';
    INSERT INTO job_change_acknowledgements(application_id,job_id,from_version_id,proposed_version_id,seq)
        SELECT a.id,a.job_id,t.id,NEW.current_version_id,
            (SELECT coalesce(max(seq),0)+1 FROM job_change_acknowledgements WHERE application_id=a.id)
        FROM applications a JOIN jd_terms t ON t.id=effective_jd(a.id)
        WHERE a.job_id=NEW.id AND a.closed_at IS NULL AND proposed.terms IS DISTINCT FROM t.terms;
    UPDATE applications SET rev=rev+1,waiting_on=CASE WHEN EXISTS(
        SELECT FROM job_change_acknowledgements WHERE application_id=applications.id AND state='PENDING'
        UNION ALL SELECT FROM document_requests WHERE application_id=applications.id AND state='PENDING' AND due_at>now()
        ) THEN 'CANDIDATE' ELSE 'RECRUITER' END WHERE job_id=NEW.id AND closed_at IS NULL;
    RETURN NEW;
END $$;
CREATE TRIGGER suggest_terms AFTER UPDATE OF current_version_id ON jobs
    FOR EACH ROW WHEN (OLD.current_version_id IS NOT NULL AND NEW.current_version_id IS NOT NULL AND NEW.current_version_id IS DISTINCT FROM OLD.current_version_id)
    EXECUTE FUNCTION propose_changed_terms();

-- A separate projection for the assigned recruiter's minimal history.
CREATE VIEW closed_application_log AS
SELECT a.id,a.job_id,a.state,a.created_at,a.closed_at,jd.title,c.name AS company,rc.user_id AS recruiter
FROM applications a JOIN jobs j ON j.id=a.job_id JOIN companies c ON c.id=j.company_id
JOIN recruiting_companies rc ON rc.company_id=j.company_id AND rc.member_id=j.owner_member_id
JOIN job_versions jd ON jd.id=a.submitted_version_id JOIN candidates candidate ON candidate.id=a.candidate_id
WHERE a.closed_at IS NOT NULL AND candidate.user_id<>rc.user_id
  AND NOT EXISTS(SELECT FROM job_restrictions WHERE job_id=j.id AND lifted_at IS NULL);

CREATE OR REPLACE FUNCTION guard_submission() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='UPDATE' THEN
        IF (NEW.candidate_id,NEW.job_id,NEW.resume_version_id,NEW.submitted_version_id,NEW.previous_id,NEW.created_at)
            IS DISTINCT FROM (OLD.candidate_id,OLD.job_id,OLD.resume_version_id,OLD.submitted_version_id,OLD.previous_id,OLD.created_at)
        THEN RAISE EXCEPTION 'Submission references are immutable'; END IF;
        RETURN NEW;
    END IF;
    PERFORM lock_submission_scope(NEW.job_id,NEW.candidate_id);
    PERFORM 1 FROM candidates c JOIN users u ON u.id=c.user_id AND u.state='ACTIVE' AND u.email_verified_at IS NOT NULL
        JOIN user_roles ur ON ur.user_id=c.user_id AND ur.revoked_at IS NULL JOIN roles role ON role.id=ur.role_id AND role.code='CANDIDATE'
        JOIN resume_versions v ON v.candidate_id=c.id JOIN resumes r ON r.id=v.resume_id
        JOIN files f ON f.id=v.file_id AND f.owner_id=c.user_id
        JOIN jobs j ON j.id=NEW.job_id JOIN recruiting_companies rc ON rc.company_id=j.company_id AND rc.member_id=j.owner_member_id
        JOIN job_versions jd ON jd.id=j.current_version_id AND jd.state='APPROVED'
        WHERE c.id=NEW.candidate_id AND v.id=NEW.resume_version_id AND r.archived_at IS NULL
          AND f.state='READY' AND f.deleted_at IS NULL AND f.purpose='RESUME'
          AND rc.user_id<>c.user_id AND j.state='OPEN' AND j.closes_at>clock_timestamp() AND jd.id=NEW.submitted_version_id
          AND NOT EXISTS (SELECT FROM job_restrictions WHERE job_id=j.id AND lifted_at IS NULL)
        FOR SHARE OF u,ur,r,f;
    IF NOT FOUND OR NEW.state<>'APPLIED' THEN
        RAISE EXCEPTION 'Submission unavailable' USING ERRCODE='23514';
    END IF;
    IF NEW.previous_id IS NULL THEN
        IF EXISTS(SELECT FROM applications WHERE candidate_id=NEW.candidate_id AND job_id=NEW.job_id)
        THEN RAISE EXCEPTION 'Previous receipt required' USING ERRCODE='23514'; END IF;
    ELSE
        PERFORM id FROM applications WHERE id=NEW.previous_id AND candidate_id=NEW.candidate_id
            AND job_id=NEW.job_id AND state='WITHDRAWN' AND closed_at IS NOT NULL FOR UPDATE;
        IF NOT FOUND THEN RAISE EXCEPTION 'Only a withdrawal permits another submission' USING ERRCODE='23514'; END IF;
    END IF;
    RETURN NEW;
END $$;
