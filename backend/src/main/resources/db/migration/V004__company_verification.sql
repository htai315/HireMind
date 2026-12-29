-- M1-03. Private documents, company review, assignments and task-specific permissions.
CREATE TABLE files (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id uuid NOT NULL REFERENCES users,
    object_key text NOT NULL UNIQUE,
    media_type text NOT NULL,
    byte_size bigint NOT NULL CHECK (byte_size > 0),
    checksum text NOT NULL,
    purpose text NOT NULL CHECK (purpose IN ('RESUME','PHOTO','VERIFICATION','OFFER','SUPPLEMENT','PREVIEW')),
    state text NOT NULL DEFAULT 'STAGED' CHECK (state IN ('STAGED','READY','FAILED','QUARANTINED','DELETED')),
    purge_after timestamptz, deleted_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0),
    CHECK (purpose NOT IN ('RESUME','SUPPLEMENT') OR (byte_size<=10485760 AND media_type IN
        ('application/pdf','application/vnd.openxmlformats-officedocument.wordprocessingml.document')))
);
CREATE INDEX ON files(owner_id);
CREATE INDEX ON files(state,purge_after);

CREATE TABLE companies (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name text NOT NULL, legal_key text UNIQUE, about text, website text,
    logo_id uuid REFERENCES files, cover_id uuid REFERENCES files,
    verification text NOT NULL DEFAULT 'DRAFT' CHECK (verification IN
        ('DRAFT','PENDING_VERIFICATION','VERIFIED','NEEDS_REVISION','REJECTED')),
    operation text NOT NULL DEFAULT 'ACTIVE' CHECK (operation IN ('ACTIVE','SUSPENDED','DEACTIVATED')),
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0)
);
CREATE TABLE company_verifications (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id uuid NOT NULL REFERENCES companies,
    submitted_by uuid NOT NULL REFERENCES users, reviewer_id uuid REFERENCES users,
    legal_data jsonb NOT NULL DEFAULT '{}',
    state text NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','VERIFIED','NEEDS_REVISION','REJECTED')),
    reason text, decided_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0),
    CHECK (submitted_by<>reviewer_id)
);
CREATE UNIQUE INDEX ON company_verifications(company_id) WHERE state='PENDING';
CREATE UNIQUE INDEX ON company_verifications((legal_data->>'key')) WHERE state='PENDING';
CREATE INDEX ON company_verifications(company_id,created_at DESC);
CREATE INDEX ON company_verifications(submitted_by);
CREATE INDEX ON company_verifications(reviewer_id);
CREATE TABLE verification_documents (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    verification_id uuid NOT NULL REFERENCES company_verifications, file_id uuid NOT NULL REFERENCES files,
    label text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0),
    UNIQUE(verification_id,file_id)
);
CREATE INDEX ON verification_documents(file_id);

CREATE TABLE recruiter_profiles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL UNIQUE REFERENCES users,
    work_email text NOT NULL, avatar_id uuid REFERENCES files,
    verified_at timestamptz, title text, phone text,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0)
);
CREATE UNIQUE INDEX ON recruiter_profiles(work_email) WHERE verified_at IS NOT NULL;
CREATE TABLE memberships (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id uuid NOT NULL REFERENCES companies, recruiter_id uuid NOT NULL REFERENCES recruiter_profiles,
    state text NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','ACTIVE','REVOKED','SUSPENDED')),
    ended_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0),
    UNIQUE(id,company_id)
);
CREATE UNIQUE INDEX ON memberships(company_id) WHERE state IN ('PENDING','ACTIVE');
CREATE UNIQUE INDEX ON memberships(recruiter_id) WHERE state IN ('PENDING','ACTIVE');
CREATE INDEX ON memberships(company_id);
CREATE INDEX ON memberships(recruiter_id);

CREATE TABLE handovers (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id uuid NOT NULL REFERENCES companies, former_member_id uuid,
    successor_id uuid REFERENCES recruiter_profiles, reviewer_id uuid REFERENCES users,
    state text NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','UNDER_REVIEW','APPROVED','REJECTED')),
    reason text NOT NULL, closed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0),
    FOREIGN KEY(former_member_id,company_id) REFERENCES memberships(id,company_id)
);
CREATE UNIQUE INDEX ON handovers(company_id) WHERE state IN ('PENDING','UNDER_REVIEW');
CREATE UNIQUE INDEX ON handovers(successor_id) WHERE state IN ('PENDING','UNDER_REVIEW');
CREATE INDEX ON handovers(former_member_id);
CREATE INDEX ON handovers(reviewer_id);
CREATE TABLE handover_proofs (
    handover_id uuid PRIMARY KEY REFERENCES handovers,
    file_id uuid NOT NULL UNIQUE REFERENCES files, basis text NOT NULL,
    decision_reason text
);

CREATE TABLE admin_permissions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), user_id uuid NOT NULL REFERENCES users,
    permission text NOT NULL, revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0)
);
CREATE UNIQUE INDEX ON admin_permissions(user_id,permission) WHERE revoked_at IS NULL;
CREATE TABLE audit_entries (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), actor_id uuid REFERENCES users,
    action text NOT NULL, resource_type text NOT NULL, resource_id uuid NOT NULL,
    outcome text NOT NULL, request_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(), rev bigint NOT NULL DEFAULT 1 CHECK (rev>0)
);
CREATE INDEX ON audit_entries(resource_type,resource_id,created_at);
CREATE INDEX ON audit_entries(actor_id);
CREATE INDEX ON audit_entries(request_id);

-- Assignment eligibility is independent of the company's legal and operational states.
CREATE VIEW eligible_recruiters AS
    SELECT p.* FROM recruiter_profiles p JOIN users u ON p.user_id=u.id
    JOIN user_roles g ON g.user_id=u.id AND g.revoked_at IS NULL
    JOIN roles r ON g.role_id=r.id AND r.code='RECRUITER'
    WHERE u.state='ACTIVE' AND u.email_verified_at IS NOT NULL AND p.verified_at IS NOT NULL;
CREATE VIEW recruiting_companies AS
    SELECT c.id AS company_id,m.id AS member_id,p.user_id
    FROM companies c JOIN memberships m ON m.company_id=c.id AND m.state='ACTIVE'
    JOIN eligible_recruiters p ON p.id=m.recruiter_id
    WHERE c.verification='VERIFIED' AND c.operation='ACTIVE';

-- Losing account access ends the assignment even if the account is subsequently unlocked.
CREATE FUNCTION suspend_assignment() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE member memberships%ROWTYPE;
BEGIN
    FOR member IN UPDATE memberships SET state='SUSPENDED',ended_at=now(),rev=rev+1
        WHERE state='ACTIVE' AND recruiter_id IN (SELECT id FROM recruiter_profiles WHERE user_id=NEW.id)
        RETURNING *
    LOOP
        INSERT INTO handovers(company_id,former_member_id,reason)
        VALUES(member.company_id,member.id,'Cần xác minh người phụ trách mới') ON CONFLICT DO NOTHING;
        UPDATE companies SET rev=rev+1 WHERE id=member.company_id;
        INSERT INTO audit_entries(action,resource_type,resource_id,outcome,request_id)
        VALUES('ASSIGNMENT_ENDED','membership',member.id,'SUSPENDED',gen_random_uuid());
    END LOOP;
    UPDATE sessions SET revoked_at=now(),rev=rev+1 WHERE user_id=NEW.id AND revoked_at IS NULL;
    RETURN NEW;
END $$;
CREATE TRIGGER suspend_on_lock AFTER UPDATE OF state,email_verified_at ON users
    FOR EACH ROW WHEN (OLD.state='ACTIVE' AND (NEW.state<>'ACTIVE' OR NEW.email_verified_at IS NULL))
    EXECUTE FUNCTION suspend_assignment();
