CREATE EXTENSION IF NOT EXISTS unaccent;
CREATE TABLE jobs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id uuid NOT NULL REFERENCES companies,
    owner_member_id uuid NOT NULL,
    demand_key uuid NOT NULL DEFAULT gen_random_uuid(),
    copied_from_id uuid REFERENCES jobs,
    state text NOT NULL DEFAULT 'DRAFT' CHECK(state IN ('DRAFT','OPEN','PAUSED','CLOSED','EXPIRED')),
    current_version_id uuid, closes_at timestamptz, headcount integer NOT NULL DEFAULT 1 CHECK(headcount>0),
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    FOREIGN KEY(owner_member_id,company_id) REFERENCES memberships(id,company_id),
    CHECK(state NOT IN ('OPEN','PAUSED','EXPIRED') OR (current_version_id IS NOT NULL AND closes_at IS NOT NULL))
);
CREATE INDEX ON jobs(company_id,created_at DESC);
CREATE INDEX ON jobs(closes_at) WHERE state IN ('OPEN','PAUSED');

-- Incomplete edits never mutate the version a reviewer or applicant has seen.
CREATE TABLE job_drafts (
    job_id uuid PRIMARY KEY REFERENCES jobs, body jsonb NOT NULL, updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE job_versions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), job_id uuid NOT NULL REFERENCES jobs,
    version_no integer NOT NULL CHECK(version_no>0), title text NOT NULL, description text NOT NULL,
    position text NOT NULL, level text NOT NULL, employment text NOT NULL, experience text NOT NULL,
    work_mode text NOT NULL CHECK(work_mode IN ('ONSITE','REMOTE','HYBRID')),
    onsite_frequency text NOT NULL, timezone text NOT NULL, relocation boolean NOT NULL, flexible boolean NOT NULL,
    benefits text NOT NULL, process text NOT NULL, headcount integer NOT NULL CHECK(headcount>0),
    proposed_end timestamptz NOT NULL,
    state text NOT NULL DEFAULT 'PENDING_REVIEW' CHECK(state IN ('PENDING_REVIEW','APPROVED','NEEDS_REVISION','REJECTED','WITHDRAWN')),
    confirmed_at timestamptz NOT NULL DEFAULT now(), published_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1,
    UNIQUE(job_id,version_no), UNIQUE(id,job_id), CHECK((state='APPROVED')=(published_at IS NOT NULL))
);
ALTER TABLE jobs ADD FOREIGN KEY(current_version_id,id) REFERENCES job_versions(id,job_id);
CREATE TABLE job_salaries (
    job_version_id uuid PRIMARY KEY REFERENCES job_versions,
    kind text NOT NULL, basis text CHECK(basis IN ('GROSS','NET')),
    period text NOT NULL CHECK(period IN ('MONTH','HOUR','PROJECT')),
    floor_vnd bigint CHECK(floor_vnd>0), ceiling_vnd bigint CHECK(ceiling_vnd>0),
    CHECK((kind='NEGOTIABLE' AND floor_vnd IS NULL AND ceiling_vnd IS NULL)
       OR (kind IN ('FIXED','MINIMUM') AND floor_vnd IS NOT NULL AND ceiling_vnd IS NULL)
       OR (kind='MAXIMUM' AND floor_vnd IS NULL AND ceiling_vnd IS NOT NULL)
       OR (kind='RANGE' AND floor_vnd IS NOT NULL AND ceiling_vnd IS NOT NULL AND ceiling_vnd>=floor_vnd))
);
CREATE TABLE job_locations (
    job_version_id uuid NOT NULL REFERENCES job_versions, kind text NOT NULL CHECK(kind IN ('OFFICE','ALLOWED')),
    region text NOT NULL, position integer NOT NULL, PRIMARY KEY(job_version_id,kind,position)
);
CREATE TABLE requirements (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), job_version_id uuid NOT NULL REFERENCES job_versions,
    parent_id uuid, kind text NOT NULL CHECK(kind IN ('LEAF','ANY_OF','ALL_OF','AT_LEAST_N')),
    importance text NOT NULL CHECK(importance IN ('REQUIRED','PREFERRED')), min_count integer,
    skill_id uuid REFERENCES skills, wording text NOT NULL, position integer NOT NULL,
    UNIQUE(id,job_version_id), FOREIGN KEY(parent_id,job_version_id) REFERENCES requirements(id,job_version_id)
);
CREATE INDEX ON requirements(job_version_id,position);
CREATE TABLE job_reviews (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), job_id uuid NOT NULL REFERENCES jobs,
    job_version_id uuid NOT NULL, reviewer_id uuid REFERENCES users, kind text NOT NULL CHECK(kind IN ('PUBLISH','EXTEND')),
    proposed_end timestamptz NOT NULL, reason text, decided_at timestamptz, created_at timestamptz NOT NULL DEFAULT now(),
    state text NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','APPROVED','RETURNED','REJECTED','WITHDRAWN')),
    FOREIGN KEY(job_version_id,job_id) REFERENCES job_versions(id,job_id)
);
CREATE UNIQUE INDEX ON job_reviews(job_id) WHERE state='PENDING';
CREATE INDEX ON job_reviews(job_version_id);
CREATE TABLE job_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), job_id uuid NOT NULL REFERENCES jobs, version_id uuid,
    actor_id uuid REFERENCES users, event_type text NOT NULL, reason text, created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY(version_id,job_id) REFERENCES job_versions(id,job_id)
);
CREATE INDEX ON job_events(job_id,created_at DESC);
CREATE TABLE job_restrictions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), job_id uuid NOT NULL REFERENCES jobs, actor_id uuid NOT NULL REFERENCES users,
    reason text NOT NULL, starts_at timestamptz NOT NULL DEFAULT now(), lifted_at timestamptz
);
CREATE UNIQUE INDEX ON job_restrictions(job_id) WHERE lifted_at IS NULL;

CREATE TABLE job_search_documents (
    job_id uuid PRIMARY KEY REFERENCES jobs, job_version_id uuid NOT NULL UNIQUE,
    keywords text NOT NULL, public_text text NOT NULL, rev bigint NOT NULL DEFAULT 1,
    search_vector tsvector GENERATED ALWAYS AS (to_tsvector('simple'::regconfig,keywords || ' ' || public_text)) STORED,
    FOREIGN KEY(job_version_id,job_id) REFERENCES job_versions(id,job_id)
);
CREATE INDEX ON job_search_documents USING gin(search_vector);

CREATE FUNCTION guard_job_version() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.state <> 'PENDING_REVIEW' OR
       to_jsonb(NEW)-ARRAY['state','published_at','rev'] <> to_jsonb(OLD)-ARRAY['state','published_at','rev']
    THEN RAISE EXCEPTION 'Immutable JD'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER freeze_jd BEFORE UPDATE ON job_versions FOR EACH ROW EXECUTE FUNCTION guard_job_version();

CREATE FUNCTION guard_jd_part() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='UPDATE' OR NOT EXISTS (
        SELECT FROM job_versions WHERE id=NEW.job_version_id AND state='PENDING_REVIEW' FOR SHARE
    ) OR EXISTS (SELECT FROM job_reviews WHERE job_version_id=NEW.job_version_id)
    THEN RAISE EXCEPTION 'Immutable JD details'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER freeze_salary BEFORE INSERT OR UPDATE ON job_salaries FOR EACH ROW EXECUTE FUNCTION guard_jd_part();
CREATE TRIGGER freeze_place BEFORE INSERT OR UPDATE ON job_locations FOR EACH ROW EXECUTE FUNCTION guard_jd_part();
CREATE TRIGGER freeze_requirement BEFORE INSERT OR UPDATE ON requirements FOR EACH ROW EXECUTE FUNCTION guard_jd_part();

-- Handovers transfer assignment, never publication state or deadlines.
CREATE FUNCTION assign_company_jobs() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE jobs SET owner_member_id=NEW.id,rev=rev+1 WHERE company_id=NEW.company_id AND owner_member_id<>NEW.id;
    RETURN NEW;
END $$;
CREATE TRIGGER assign_company_jobs AFTER INSERT OR UPDATE OF state ON memberships
    FOR EACH ROW WHEN (NEW.state='ACTIVE') EXECUTE FUNCTION assign_company_jobs();

CREATE VIEW job_state AS
SELECT j.*,CASE WHEN j.state IN ('OPEN','PAUSED') AND j.closes_at<=statement_timestamp()
                 THEN 'EXPIRED' ELSE j.state END AS effective,
       EXISTS(SELECT FROM job_restrictions r WHERE r.job_id=j.id AND r.lifted_at IS NULL) AS restricted,
       EXISTS(SELECT FROM recruiting_companies c WHERE c.company_id=j.company_id AND c.member_id=j.owner_member_id) AS eligible
FROM jobs j;

CREATE VIEW jd_content AS
SELECT v.*,s.kind,s.basis,s.period,s.floor_vnd,s.ceiling_vnd,
       COALESCE(l.office,'') AS office,COALESCE(l.allowed,'') AS allowed,
       COALESCE(q.mandatory,'') AS mandatory,COALESCE(q.preferred,'') AS preferred
FROM job_versions v JOIN job_salaries s ON s.job_version_id=v.id
LEFT JOIN LATERAL (
    SELECT string_agg(region,', ' ORDER BY position) FILTER(WHERE kind='OFFICE') AS office,
           string_agg(region,', ' ORDER BY position) FILTER(WHERE kind='ALLOWED') AS allowed
    FROM job_locations WHERE job_version_id=v.id
) l ON true
LEFT JOIN LATERAL (
    SELECT string_agg(wording,E'\n' ORDER BY position) FILTER(WHERE importance='REQUIRED') AS mandatory,
           string_agg(wording,E'\n' ORDER BY position) FILTER(WHERE importance='PREFERRED') AS preferred
    FROM requirements WHERE job_version_id=v.id AND parent_id IS NULL
) q ON true;

CREATE VIEW public_jobs AS
SELECT j.id,j.company_id,c.name AS company,c.about,j.closes_at,v.id AS version_id,v.version_no,
       v.title,v.position,v.description,v.level,v.employment,v.experience,v.work_mode,v.onsite_frequency,
       v.timezone,v.relocation,v.flexible,v.benefits,v.process,v.headcount,v.published_at,
       v.kind,v.basis,v.period,v.floor_vnd,v.ceiling_vnd,v.office,v.allowed,v.mandatory,v.preferred
FROM job_state j JOIN companies c ON c.id=j.company_id
JOIN jd_content v ON v.id=j.current_version_id AND v.job_id=j.id AND v.state='APPROVED'
WHERE j.effective='OPEN' AND j.eligible AND NOT j.restricted;
