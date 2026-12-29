CREATE TABLE applications (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    candidate_id uuid NOT NULL REFERENCES candidates, job_id uuid NOT NULL REFERENCES jobs,
    resume_version_id uuid NOT NULL, submitted_version_id uuid NOT NULL,
    previous_id uuid UNIQUE, state text NOT NULL DEFAULT 'APPLIED' CHECK(state IN
        ('APPLIED','REVIEWING','SHORTLISTED','INTERVIEW_SCHEDULED','INTERVIEWED','OFFERED',
         'OFFER_REVIEW','OFFER_ACCEPTED','HIRED','REJECTED','WITHDRAWN','OFFER_DECLINED','CANCELLED_AFTER_ACCEPTANCE')),
    waiting_on text NOT NULL DEFAULT 'RECRUITER' CHECK(waiting_on IN ('CANDIDATE','RECRUITER','SUPPORT','NONE')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), last_event_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    closed_at timestamptz, rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    UNIQUE(id,job_id), UNIQUE(id,candidate_id), UNIQUE(id,candidate_id,job_id),
    UNIQUE(id,candidate_id,resume_version_id,submitted_version_id),
    FOREIGN KEY(resume_version_id,candidate_id) REFERENCES resume_versions(id,candidate_id),
    FOREIGN KEY(submitted_version_id,job_id) REFERENCES job_versions(id,job_id),
    FOREIGN KEY(previous_id,candidate_id,job_id) REFERENCES applications(id,candidate_id,job_id),
    CHECK((closed_at IS NOT NULL)=(state IN ('HIRED','REJECTED','WITHDRAWN','OFFER_DECLINED','CANCELLED_AFTER_ACCEPTANCE')))
);
CREATE UNIQUE INDEX one_open_application ON applications(candidate_id,job_id) WHERE closed_at IS NULL;
CREATE INDEX ON applications(job_id,state,last_event_at);
CREATE INDEX ON applications(candidate_id,created_at DESC);
CREATE INDEX ON applications(resume_version_id);
CREATE INDEX ON applications(submitted_version_id);
ALTER TABLE file_access_log ADD FOREIGN KEY(application_id) REFERENCES applications;

CREATE TABLE application_snapshots (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), application_id uuid NOT NULL UNIQUE REFERENCES applications,
    email text NOT NULL CHECK(btrim(email)<>''), phone text, cover_letter text,
    shared_fields jsonb NOT NULL DEFAULT '{}', confirmed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1
);
CREATE TABLE application_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), application_id uuid NOT NULL REFERENCES applications,
    seq integer NOT NULL CHECK(seq>0), actor_id uuid REFERENCES users, event_type text NOT NULL,
    from_state text, to_state text NOT NULL, public_message text,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), rev bigint NOT NULL DEFAULT 1,
    UNIQUE(application_id,seq)
);
CREATE TABLE command_receipts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), actor_id uuid NOT NULL REFERENCES users,
    operation text NOT NULL, request_key text NOT NULL, fingerprint text NOT NULL,
    application_id uuid REFERENCES applications, response_code integer NOT NULL, result_ref uuid,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1,
    UNIQUE(actor_id,operation,request_key)
);
CREATE INDEX ON command_receipts(application_id);
CREATE TABLE outbox_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), event_type text NOT NULL, aggregate_type text NOT NULL,
    aggregate_id uuid NOT NULL, aggregate_rev bigint NOT NULL, event_key text NOT NULL UNIQUE, payload jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1
);
CREATE INDEX ON outbox_events(aggregate_type,aggregate_id,aggregate_rev);
CREATE TABLE outbox_deliveries (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), event_id uuid NOT NULL REFERENCES outbox_events,
    consumer text NOT NULL, state text NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','RUNNING','SUCCESS','FAILED','DEAD','SKIPPED')),
    attempts integer NOT NULL DEFAULT 0, next_run_at timestamptz NOT NULL DEFAULT now(),
    lease_until timestamptz, lease_token uuid, last_error text, completed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1, UNIQUE(event_id,consumer)
);
CREATE INDEX ON outbox_deliveries(state,next_run_at);

-- P38. A personal parse and an analysis on a submitted application have disjoint scopes.
ALTER TABLE consent_grants DROP CONSTRAINT consent_grants_purpose_check,
    DROP CONSTRAINT consent_grants_check,
    ADD CHECK ((purpose='CV_PARSING' AND scope_key=resume_version_id::text AND job_version_id IS NULL AND application_id IS NULL)
        OR (purpose='RECRUITER_ANALYSIS' AND application_id IS NOT NULL AND job_version_id IS NOT NULL AND scope_key=application_id::text)),
    ADD FOREIGN KEY(application_id,candidate_id,resume_version_id,job_version_id)
        REFERENCES applications(id,candidate_id,resume_version_id,submitted_version_id);
CREATE INDEX ON consent_grants(application_id) WHERE application_id IS NOT NULL;

-- Lock the company before its job, matching handover. The candidate row serializes
-- competing receipts from the same applicant, including across different jobs.
CREATE FUNCTION lock_submission_scope(p_job uuid,p_candidate uuid) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    PERFORM c.id FROM companies c JOIN jobs j ON j.company_id=c.id WHERE j.id=p_job FOR SHARE OF c;
    PERFORM rc.company_id FROM recruiting_companies rc JOIN jobs j ON j.company_id=rc.company_id
        WHERE j.id=p_job FOR SHARE OF rc;
    PERFORM id FROM jobs WHERE id=p_job FOR UPDATE;
    PERFORM id FROM candidates WHERE id=p_candidate FOR UPDATE;
END $$;

CREATE FUNCTION guard_submission() RETURNS trigger LANGUAGE plpgsql AS $$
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
    IF NOT FOUND OR NEW.state<>'APPLIED' OR NEW.previous_id IS NOT NULL OR EXISTS (
        SELECT FROM applications WHERE candidate_id=NEW.candidate_id AND job_id=NEW.job_id
    ) THEN RAISE EXCEPTION 'Submission unavailable' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_submission BEFORE INSERT OR UPDATE ON applications FOR EACH ROW EXECUTE FUNCTION guard_submission();
CREATE FUNCTION immutable_submission_data() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Immutable submission record';
END $$;
CREATE TRIGGER freeze_snapshot BEFORE UPDATE ON application_snapshots FOR EACH ROW EXECUTE FUNCTION immutable_submission_data();
CREATE TRIGGER freeze_history BEFORE UPDATE ON application_history FOR EACH ROW EXECUTE FUNCTION immutable_submission_data();
CREATE TRIGGER freeze_receipt BEFORE UPDATE ON command_receipts FOR EACH ROW EXECUTE FUNCTION immutable_submission_data();
CREATE TRIGGER freeze_outbox BEFORE UPDATE ON outbox_events FOR EACH ROW EXECUTE FUNCTION immutable_submission_data();

-- An archive in the personal library does not remove a valid submitted version.
-- Closure of a posting stops new applications, not handling of existing ones.
CREATE VIEW readable_submissions AS
SELECT a.id,a.candidate_id,a.job_id,a.resume_version_id,a.submitted_version_id,a.state,a.created_at,a.rev,
    c.user_id AS applicant,CASE WHEN a.closed_at IS NULL AND rc.user_id<>c.user_id AND u.state='ACTIVE'
       AND NOT EXISTS (SELECT FROM job_restrictions x WHERE x.job_id=a.job_id AND x.lifted_at IS NULL)
       THEN rc.user_id END AS recruiter,
    j.company_id,v.file_id,v.original_name,v.version_no AS cv_number,d.version_no AS jd_number,d.title,
    s.email,s.phone,s.cover_letter,s.shared_fields->>'company' AS company,s.confirmed_at,
    g.id AS grant_id
FROM applications a JOIN candidates c ON c.id=a.candidate_id JOIN users u ON u.id=c.user_id
JOIN application_snapshots s ON s.application_id=a.id JOIN jobs j ON j.id=a.job_id
JOIN resume_versions v ON a.resume_version_id=v.id JOIN job_versions d ON d.id=a.submitted_version_id
LEFT JOIN recruiting_companies rc ON rc.company_id=j.company_id AND rc.member_id=j.owner_member_id
LEFT JOIN consent_grants g ON g.application_id=a.id AND g.purpose='RECRUITER_ANALYSIS' AND g.revoked_at IS NULL;
