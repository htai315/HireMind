-- M2-01 · DB 02 groups 03–05. Only the owner can manage their library.
CREATE TABLE candidates (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), user_id uuid NOT NULL UNIQUE REFERENCES users,
    contact_email text, phone text, bio text, avatar_id uuid REFERENCES files,
    readiness text NOT NULL DEFAULT 'NOT_LOOKING' CHECK(readiness IN
        ('NOT_LOOKING','ACTIVELY_LOOKING','OPEN_TO_OPPORTUNITIES','TEMPORARILY_PAUSED')),
    available_on date, notice_days integer CHECK(notice_days>=0), relocation boolean NOT NULL DEFAULT false,
    timezone text, onsite boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0)
);
CREATE TABLE career_goals (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    current_position text, target_position text NOT NULL, target_level text, direction text,
    mode text NOT NULL DEFAULT 'TARGET' CHECK(mode IN ('CURRENT','TARGET','MIXED')),
    preferred_tech jsonb NOT NULL DEFAULT '{}', created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1 CHECK(rev>0), UNIQUE(candidate_id,target_position)
);
CREATE TABLE preferences (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    kind text NOT NULL CHECK(kind IN ('POSITION','LOCATION','SALARY','MODE','SKILL','TIMEZONE','FREQUENCY')),
    importance text NOT NULL CHECK(importance IN ('REQUIRED','PREFERRED')), criteria jsonb NOT NULL DEFAULT '{}',
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0)
);
CREATE INDEX ON preferences(candidate_id);
CREATE TABLE experiences (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    employer text NOT NULL, title text NOT NULL,
    kind text NOT NULL CHECK(kind IN ('INTERN','PART_TIME','FULL_TIME','FREELANCE')),
    started_on date, ended_on date, ongoing boolean NOT NULL DEFAULT false,
    workload numeric(5,4) CHECK(workload>0 AND workload<=1), details text, confirmed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    CHECK(ended_on>=started_on), CHECK(NOT ongoing OR ended_on IS NULL)
);
CREATE INDEX ON experiences(candidate_id);
CREATE TABLE projects (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    name text NOT NULL, description text NOT NULL, started_on date, ended_on date, link text,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    CHECK(ended_on>=started_on)
);
CREATE INDEX ON projects(candidate_id);
CREATE TABLE profile_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    kind text NOT NULL CHECK(kind IN ('EDUCATION','CERTIFICATE','LANGUAGE','LINK')),
    title text NOT NULL, details jsonb NOT NULL DEFAULT '{}',
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0)
);
CREATE INDEX ON profile_items(candidate_id);

CREATE TABLE resumes (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    name text NOT NULL, slot integer CHECK(slot BETWEEN 1 AND 10), archived_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    UNIQUE(candidate_id,slot), UNIQUE(id,candidate_id), CHECK((slot IS NULL)=(archived_at IS NOT NULL))
);
CREATE TABLE resume_versions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), resume_id uuid NOT NULL,
    candidate_id uuid NOT NULL REFERENCES candidates, version_no integer NOT NULL CHECK(version_no>0),
    file_id uuid NOT NULL UNIQUE REFERENCES files, original_name text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    UNIQUE(resume_id,version_no), UNIQUE(id,candidate_id),
    FOREIGN KEY(resume_id,candidate_id) REFERENCES resumes(id,candidate_id)
);
CREATE TABLE resume_defaults (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL UNIQUE REFERENCES candidates,
    resume_version_id uuid NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    FOREIGN KEY(resume_version_id,candidate_id) REFERENCES resume_versions(id,candidate_id)
);
CREATE TABLE file_access_log (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), file_id uuid NOT NULL REFERENCES files,
    actor_id uuid NOT NULL REFERENCES users, application_id uuid,
    action text NOT NULL CHECK(action IN ('OPEN','PREVIEW','STREAM')),
    decision text NOT NULL CHECK(decision IN ('ALLOW','DENY')), reason_code text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0)
);
CREATE INDEX ON file_access_log(file_id,created_at);
CREATE FUNCTION verify_resume_file() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='UPDATE' THEN RAISE EXCEPTION 'resume versions are immutable'; END IF;
    PERFORM 1 FROM files f JOIN candidates c ON f.owner_id=c.user_id
        JOIN resumes r ON r.candidate_id=c.id AND r.id=NEW.resume_id
        WHERE c.id=NEW.candidate_id AND f.id=NEW.file_id AND r.archived_at IS NULL
          AND f.state='READY' AND f.purpose='RESUME' AND f.deleted_at IS NULL FOR SHARE OF f,r;
    IF NOT FOUND THEN RAISE EXCEPTION 'invalid resume file'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER verify_resume_file BEFORE INSERT OR UPDATE ON resume_versions
    FOR EACH ROW EXECUTE FUNCTION verify_resume_file();
CREATE FUNCTION protect_resume_object() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.purpose='RESUME' AND (NEW.owner_id,NEW.object_key,NEW.purpose,NEW.checksum,NEW.media_type,NEW.byte_size)
        IS DISTINCT FROM (OLD.owner_id,OLD.object_key,OLD.purpose,OLD.checksum,OLD.media_type,OLD.byte_size)
    THEN RAISE EXCEPTION 'resume objects are immutable'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER protect_resume_object BEFORE UPDATE ON files
    FOR EACH ROW EXECUTE FUNCTION protect_resume_object();
CREATE FUNCTION verify_resume_default() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM 1 FROM resume_versions v JOIN resumes r ON r.id=v.resume_id JOIN files f ON f.id=v.file_id
        WHERE v.id=NEW.resume_version_id AND v.candidate_id=NEW.candidate_id AND r.archived_at IS NULL
          AND f.state='READY' AND f.deleted_at IS NULL FOR SHARE OF r,f;
    IF NOT FOUND THEN RAISE EXCEPTION 'inactive default'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER verify_resume_default BEFORE INSERT OR UPDATE ON resume_defaults
    FOR EACH ROW EXECUTE FUNCTION verify_resume_default();
CREATE FUNCTION clear_resume_default() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    DELETE FROM resume_defaults d USING resume_versions v
        WHERE d.resume_version_id=v.id AND v.resume_id=NEW.id;
    RETURN NEW;
END $$;
CREATE TRIGGER clear_resume_default AFTER UPDATE OF archived_at ON resumes
    FOR EACH ROW WHEN (NEW.archived_at IS NOT NULL) EXECUTE FUNCTION clear_resume_default();

CREATE TABLE skills (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), name text NOT NULL, normalized_name text NOT NULL UNIQUE,
    state text NOT NULL DEFAULT 'PROPOSED' CHECK(state IN ('PROPOSED','APPROVED','RETIRED')),
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0)
);
CREATE TABLE skill_aliases (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), skill_id uuid NOT NULL REFERENCES skills, alias_norm text NOT NULL,
    approved_by uuid REFERENCES users, retired_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0)
);
CREATE UNIQUE INDEX ON skill_aliases(alias_norm) WHERE retired_at IS NULL;
CREATE TABLE candidate_skills (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_id uuid NOT NULL REFERENCES candidates,
    skill_id uuid NOT NULL REFERENCES skills, learning boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK(rev>0),
    UNIQUE(candidate_id,skill_id)
);
CREATE TABLE skill_evidence (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), candidate_skill_id uuid NOT NULL REFERENCES candidate_skills,
    kind text NOT NULL CHECK(kind IN ('SELF_DECLARED','MENTIONED','PROJECT','WORK','CERTIFIED','LEARNING')),
    project_id uuid REFERENCES projects, experience_id uuid REFERENCES experiences,
    profile_item_id uuid REFERENCES profile_items, resume_version_id uuid REFERENCES resume_versions,
    chunk_id uuid, note text, created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1 CHECK(rev>0), CHECK(chunk_id IS NULL OR resume_version_id IS NOT NULL)
);
CREATE INDEX ON skill_evidence(candidate_skill_id);
INSERT INTO skills(name,normalized_name,state)
SELECT label,lower(label),'APPROVED' FROM unnest(ARRAY[
    'Java','JavaScript','TypeScript','React','Spring Boot','Python','FastAPI','SQL','PostgreSQL',
    'Git','Docker','Docker Compose','Kafka','Kubernetes','pgvector','RAG','C++','C#','.NET','Node.js'
]) label;
INSERT INTO skill_aliases(skill_id,alias_norm)
SELECT s.id,a.alias FROM (VALUES ('postgresql','postgres'),('javascript','js'),('typescript','ts'),
    ('spring boot','springboot'),('docker compose','docker-compose'),('kubernetes','k8s'),('node.js','nodejs'))
    a(skill,alias) JOIN skills s ON s.normalized_name=a.skill;
