-- P38. Only version-specific CV_PARSING is accepted until other scopes exist.
CREATE TABLE consent_grants (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    purpose text NOT NULL CHECK(purpose='CV_PARSING'), scope_key text NOT NULL,
    resume_version_id uuid NOT NULL, job_version_id uuid, application_id uuid,
    policy_version text NOT NULL, granted_at timestamptz NOT NULL DEFAULT now(), revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    UNIQUE(id,purpose), UNIQUE(id,resume_version_id,purpose),
    FOREIGN KEY(resume_version_id,candidate_id) REFERENCES resume_versions(id,candidate_id),
    CHECK(scope_key=resume_version_id::text AND job_version_id IS NULL AND application_id IS NULL),
    CHECK(revoked_at>=granted_at)
);
CREATE UNIQUE INDEX ON consent_grants(candidate_id,purpose,scope_key) WHERE revoked_at IS NULL;
CREATE TABLE consent_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    grant_id uuid REFERENCES consent_grants, purpose text NOT NULL, action text NOT NULL CHECK(action IN ('GRANT','DENY','REVOKE')),
    scope_key text NOT NULL, policy_version text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1 CHECK(rev>0)
);
CREATE INDEX ON consent_events(candidate_id,created_at);
CREATE TABLE ai_tasks (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), actor_id uuid NOT NULL REFERENCES users,
    grant_id uuid NOT NULL, purpose text NOT NULL CHECK(purpose='CV_PARSING'),
    kind text NOT NULL CHECK(kind='PARSE'), application_id uuid, resume_version_id uuid NOT NULL REFERENCES resume_versions,
    job_version_id uuid, request_key text NOT NULL,
    state text NOT NULL DEFAULT 'QUEUED' CHECK(state IN ('QUEUED','RUNNING','SUCCEEDED','FAILED','CANCELLED','STALE')),
    model_config jsonb NOT NULL DEFAULT '{}', error_code text, finished_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    UNIQUE(actor_id,request_key), UNIQUE(id,resume_version_id),
    FOREIGN KEY(grant_id,resume_version_id,purpose) REFERENCES consent_grants(id,resume_version_id,purpose),
    CHECK(job_version_id IS NULL AND application_id IS NULL)
);
CREATE INDEX ON ai_tasks(state,created_at);
CREATE UNIQUE INDEX ON ai_tasks(grant_id) WHERE kind='PARSE';
CREATE TABLE resume_parse_runs (
    task_id uuid PRIMARY KEY REFERENCES ai_tasks, grant_rev bigint NOT NULL, attempts int NOT NULL DEFAULT 0,
    lease_until timestamptz, issues jsonb NOT NULL DEFAULT '[]'
);
CREATE TABLE source_chunks (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), task_id uuid NOT NULL REFERENCES ai_tasks,
    resume_version_id uuid NOT NULL REFERENCES resume_versions, job_version_id uuid,
    section_key text NOT NULL, page_no integer CHECK(page_no>0), chunk_no integer NOT NULL,
    body text NOT NULL, content_hash text NOT NULL, embedding vector(384), model_key text,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    UNIQUE(task_id,chunk_no), CHECK(num_nonnulls(resume_version_id,job_version_id)=1),
    FOREIGN KEY(task_id,resume_version_id) REFERENCES ai_tasks(id,resume_version_id)
);
ALTER TABLE skill_evidence ADD FOREIGN KEY(chunk_id) REFERENCES source_chunks(id);

-- Single guard for dispatch, publication and reads. Regrant creates a different task.
CREATE VIEW active_cv_parses AS
SELECT t.id,t.rev,t.actor_id,t.state,t.resume_version_id,t.grant_id,f.id AS file_id,r.candidate_id
FROM ai_tasks t JOIN resume_parse_runs run ON run.task_id=t.id
JOIN consent_grants g ON g.id=t.grant_id AND g.rev=run.grant_rev AND g.revoked_at IS NULL
JOIN candidates c ON c.id=g.candidate_id AND c.user_id=t.actor_id
JOIN users u ON u.id=c.user_id AND u.state='ACTIVE' AND u.email_verified_at IS NOT NULL
JOIN user_roles ur ON ur.user_id=u.id AND ur.revoked_at IS NULL
JOIN roles role ON role.id=ur.role_id AND role.code='CANDIDATE'
JOIN resume_versions v ON v.id=t.resume_version_id AND v.candidate_id=c.id
JOIN resumes r ON r.id=v.resume_id AND r.archived_at IS NULL
JOIN files f ON f.id=v.file_id AND f.owner_id=u.id AND f.purpose='RESUME' AND f.state='READY' AND f.deleted_at IS NULL
WHERE t.kind='PARSE' AND t.purpose='CV_PARSING' AND t.state NOT IN ('CANCELLED','STALE');
