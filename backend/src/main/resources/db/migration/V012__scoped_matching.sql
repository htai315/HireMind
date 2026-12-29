-- A match is a separate purpose. Neither side can read the library's private parse.
ALTER TABLE consent_grants DROP CONSTRAINT consent_grants_check,
    ADD CHECK (
      (purpose='CV_PARSING' AND scope_key=resume_version_id::text AND job_version_id IS NULL AND application_id IS NULL)
      OR (purpose='CV_JD_MATCHING' AND application_id IS NULL AND job_version_id IS NOT NULL
          AND scope_key=resume_version_id::text||':'||job_version_id::text)
      OR (purpose='RECRUITER_ANALYSIS' AND application_id IS NOT NULL AND job_version_id IS NOT NULL
          AND scope_key=application_id::text)),
    ADD UNIQUE(id,job_version_id), ADD UNIQUE(id,application_id);

ALTER TABLE ai_tasks DROP CONSTRAINT ai_tasks_purpose_check, DROP CONSTRAINT ai_tasks_kind_check,
    DROP CONSTRAINT ai_tasks_check,
    ADD CHECK ((kind='PARSE' AND purpose='CV_PARSING' AND application_id IS NULL AND job_version_id IS NULL)
        OR (kind='MATCH' AND job_version_id IS NOT NULL AND
            ((purpose='CV_JD_MATCHING' AND application_id IS NULL)
             OR (purpose='RECRUITER_ANALYSIS' AND application_id IS NOT NULL)))),
    ADD FOREIGN KEY(grant_id,job_version_id) REFERENCES consent_grants(id,job_version_id),
    ADD FOREIGN KEY(grant_id,application_id) REFERENCES consent_grants(id,application_id),
    ADD UNIQUE(id,job_version_id);
CREATE UNIQUE INDEX one_match_per_actor ON ai_tasks(actor_id,grant_id) WHERE kind='MATCH' AND state NOT IN ('CANCELLED','STALE');

CREATE TABLE match_receipts (
    actor_id uuid NOT NULL REFERENCES users, request_key uuid NOT NULL,
    task_id uuid NOT NULL REFERENCES ai_tasks ON DELETE CASCADE,
    PRIMARY KEY(actor_id,request_key)
);
CREATE TABLE match_runs (
    task_id uuid PRIMARY KEY REFERENCES ai_tasks ON DELETE CASCADE,
    grant_rev bigint NOT NULL, model_key text NOT NULL, attempts int NOT NULL DEFAULT 0,
    lease_until timestamptz, issues jsonb NOT NULL DEFAULT '[]', vector_ready boolean NOT NULL DEFAULT false
);
CREATE TABLE match_passages (
    task_id uuid NOT NULL REFERENCES match_runs ON DELETE CASCADE, job_version_id uuid NOT NULL,
    chunk_no int NOT NULL, requirement_id uuid, section_key text NOT NULL, page_no integer,
    body text NOT NULL, embedding vector(384), model_key text,
    PRIMARY KEY(task_id,chunk_no),
    UNIQUE(task_id,requirement_id),
    CHECK ((embedding IS NULL)=(model_key IS NULL)),
    FOREIGN KEY(task_id,job_version_id) REFERENCES ai_tasks(id,job_version_id) ON DELETE CASCADE,
    FOREIGN KEY(requirement_id,job_version_id) REFERENCES requirements(id,job_version_id)
);

CREATE VIEW active_matches AS
SELECT t.id,t.state,t.rev,t.actor_id,t.application_id,t.grant_id,t.purpose,t.resume_version_id,t.job_version_id,
       r.model_key,f.owner_id,f.id AS file_id,r.attempts,r.lease_until,r.vector_ready
FROM ai_tasks t JOIN match_runs r ON r.task_id=t.id
JOIN consent_grants g ON g.id=t.grant_id AND g.rev=r.grant_rev AND g.revoked_at IS NULL
JOIN candidates c ON c.id=g.candidate_id
JOIN users u ON u.id=c.user_id AND u.state='ACTIVE' AND u.email_verified_at IS NOT NULL
JOIN resume_versions v ON v.id=t.resume_version_id AND v.candidate_id=c.id
JOIN resumes lib ON lib.id=v.resume_id
JOIN files f ON f.id=v.file_id AND f.owner_id=c.user_id AND f.purpose='RESUME' AND f.state='READY' AND f.deleted_at IS NULL
WHERE t.kind='MATCH' AND t.state NOT IN ('CANCELLED','STALE') AND (
    (t.purpose='CV_JD_MATCHING' AND t.actor_id=c.user_id AND lib.archived_at IS NULL
     AND EXISTS(SELECT FROM public_jobs WHERE version_id=t.job_version_id)
     AND EXISTS(SELECT FROM user_roles ur JOIN roles role ON role.id=ur.role_id
                WHERE ur.user_id=c.user_id AND ur.revoked_at IS NULL AND role.code='CANDIDATE'))
 OR (t.purpose='RECRUITER_ANALYSIS' AND EXISTS(
     SELECT FROM readable_submissions s WHERE s.id=t.application_id AND s.recruiter=t.actor_id
        AND s.grant_id=t.grant_id AND s.resume_version_id=t.resume_version_id AND effective_jd(s.id)=t.job_version_id))
);

-- Revocation, including withdrawal or acceptance of new terms, invalidates in-flight
-- leases and erases derived material in the same transaction as the grant change.
CREATE FUNCTION purge_match() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE ai_tasks SET state='CANCELLED',rev=rev+1,finished_at=now()
      WHERE grant_id=NEW.id AND kind='MATCH' AND state NOT IN ('CANCELLED','STALE');
    DELETE FROM match_runs WHERE task_id IN (SELECT id FROM ai_tasks WHERE grant_id=NEW.id AND kind='MATCH');
    RETURN NEW;
END $$;
CREATE TRIGGER purge_match AFTER UPDATE OF revoked_at ON consent_grants
    FOR EACH ROW WHEN (OLD.revoked_at IS NULL AND NEW.revoked_at IS NOT NULL AND NEW.purpose<>'CV_PARSING')
    EXECUTE FUNCTION purge_match();

CREATE FUNCTION archive_match_consent() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    WITH revoked AS (
        UPDATE consent_grants SET revoked_at=clock_timestamp(),rev=rev+1
        WHERE purpose='CV_JD_MATCHING' AND revoked_at IS NULL
          AND resume_version_id IN (SELECT id FROM resume_versions WHERE resume_id=NEW.id)
        RETURNING *
    )
    INSERT INTO consent_events(candidate_id,grant_id,purpose,action,scope_key,policy_version)
        SELECT candidate_id,id,purpose,'REVOKE',scope_key,policy_version FROM revoked;
    RETURN NEW;
END $$;
CREATE TRIGGER archive_match_consent AFTER UPDATE OF archived_at ON resumes
    FOR EACH ROW WHEN (OLD.archived_at IS NULL AND NEW.archived_at IS NOT NULL)
    EXECUTE FUNCTION archive_match_consent();
