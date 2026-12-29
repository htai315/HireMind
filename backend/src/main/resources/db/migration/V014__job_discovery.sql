-- Public JD data only. A change of the published version discards the previous index.
CREATE TABLE job_embedding_runs (
    version_id uuid PRIMARY KEY REFERENCES job_versions ON DELETE CASCADE,
    attempts int NOT NULL DEFAULT 0, lease_until timestamptz, completed_at timestamptz,
    model_key text, rev bigint NOT NULL DEFAULT 1
);
CREATE TABLE job_embeddings (
    version_id uuid NOT NULL REFERENCES job_embedding_runs ON DELETE CASCADE,
    ordinal int NOT NULL, section text NOT NULL, body text NOT NULL,
    embedding vector(384) NOT NULL, model_key text NOT NULL,
    PRIMARY KEY(version_id,ordinal)
);
CREATE FUNCTION request_job_index() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='UPDATE' THEN
        IF OLD.job_version_id=NEW.job_version_id THEN RETURN NEW; END IF;
        DELETE FROM job_embedding_runs WHERE version_id=OLD.job_version_id;
    END IF;
    INSERT INTO job_embedding_runs(version_id) VALUES (NEW.job_version_id) ON CONFLICT DO NOTHING;
    RETURN NEW;
END $$;
CREATE TRIGGER index_published_job AFTER INSERT OR UPDATE OF job_version_id ON job_search_documents
    FOR EACH ROW EXECUTE FUNCTION request_job_index();
INSERT INTO job_embedding_runs(version_id) SELECT job_version_id FROM job_search_documents;

ALTER TABLE consent_grants DROP CONSTRAINT consent_grants_check, ALTER COLUMN resume_version_id DROP NOT NULL,
    ADD CHECK (
        (purpose='JOB_RECOMMENDATION' AND scope_key=candidate_id::text AND resume_version_id IS NULL
            AND application_id IS NULL AND job_version_id IS NULL)
        OR (resume_version_id IS NOT NULL AND (
          (purpose='CV_PARSING' AND scope_key=resume_version_id::text AND job_version_id IS NULL AND application_id IS NULL)
          OR (purpose='CV_JD_MATCHING' AND application_id IS NULL AND job_version_id IS NOT NULL
              AND scope_key=resume_version_id::text||':'||job_version_id::text)
          OR (purpose='RECRUITER_ANALYSIS' AND application_id IS NOT NULL AND job_version_id IS NOT NULL
              AND scope_key=application_id::text))));
CREATE TABLE discovery_choices (
    candidate_id uuid NOT NULL REFERENCES candidates ON DELETE CASCADE,
    kind text NOT NULL CHECK(kind IN ('SAVE','HIDE_JOB','HIDE_COMPANY','FEEDBACK')),
    job_id uuid REFERENCES jobs ON DELETE CASCADE, company_id uuid REFERENCES companies ON DELETE CASCADE,
    reason text, created_at timestamptz NOT NULL DEFAULT now(),
    CHECK((kind='HIDE_COMPANY' AND job_id IS NULL AND company_id IS NOT NULL)
        OR (kind<>'HIDE_COMPANY' AND job_id IS NOT NULL AND company_id IS NULL)),
    UNIQUE NULLS NOT DISTINCT(candidate_id,kind,job_id,company_id)
);
CREATE TABLE ranking_settings (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), singleton boolean NOT NULL UNIQUE DEFAULT true CHECK(singleton),
    rerank boolean NOT NULL DEFAULT false, rev bigint NOT NULL DEFAULT 1
);
INSERT INTO ranking_settings DEFAULT VALUES;
-- Keep aggregate counts for reproducibility without retaining queries or user/profile data.
CREATE TABLE search_metrics (
    day date NOT NULL DEFAULT current_date, mode text NOT NULL, model_key text NOT NULL,
    ranker_key text NOT NULL, config_rev bigint NOT NULL, outcome text NOT NULL, runs bigint NOT NULL DEFAULT 1,
    PRIMARY KEY(day,mode,model_key,ranker_key,config_rev,outcome)
);
