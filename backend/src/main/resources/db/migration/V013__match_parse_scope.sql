-- Personal matches depend on a specific successful, separately authorized parse.
-- A recruiter must never be able to use a private parse, even on the same file.
ALTER TABLE match_runs ADD COLUMN parse_task_id uuid REFERENCES ai_tasks ON DELETE CASCADE;
CREATE INDEX ON match_runs(parse_task_id) WHERE parse_task_id IS NOT NULL;

ALTER VIEW active_matches RENAME TO scoped_matches;
CREATE VIEW active_matches AS
SELECT m.*,r.parse_task_id
FROM scoped_matches m JOIN match_runs r ON r.task_id=m.id
WHERE (m.purpose='RECRUITER_ANALYSIS' AND r.parse_task_id IS NULL)
   OR (m.purpose='CV_JD_MATCHING' AND EXISTS(
       SELECT FROM active_cv_parses p WHERE p.id=r.parse_task_id AND p.actor_id=m.actor_id
         AND p.resume_version_id=m.resume_version_id AND p.state='SUCCEEDED'));

CREATE FUNCTION revoke_dependent_matches() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    WITH revoked AS (
        UPDATE consent_grants g SET revoked_at=clock_timestamp(),rev=g.rev+1
        FROM ai_tasks t JOIN match_runs r ON r.task_id=t.id JOIN ai_tasks p ON p.id=r.parse_task_id
        WHERE p.grant_id=NEW.id AND t.grant_id=g.id AND g.purpose='CV_JD_MATCHING' AND g.revoked_at IS NULL
        RETURNING g.*
    )
    INSERT INTO consent_events(candidate_id,grant_id,purpose,action,scope_key,policy_version)
        SELECT candidate_id,id,purpose,'REVOKE',scope_key,policy_version FROM revoked;
    RETURN NEW;
END $$;
CREATE TRIGGER revoke_dependent_matches AFTER UPDATE OF revoked_at ON consent_grants
    FOR EACH ROW WHEN (NEW.purpose='CV_PARSING' AND OLD.revoked_at IS NULL AND NEW.revoked_at IS NOT NULL)
    EXECUTE FUNCTION revoke_dependent_matches();
