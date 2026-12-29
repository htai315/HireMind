-- Preserve the reason separately from the minimal audit log.
CREATE TABLE company_review_decisions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    reviewer_id uuid NOT NULL REFERENCES users,
    company_id uuid REFERENCES companies,
    user_id uuid REFERENCES users,
    action text NOT NULL,
    reason text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK (num_nonnulls(company_id,user_id)=1 AND user_id IS DISTINCT FROM reviewer_id)
);
CREATE INDEX ON company_review_decisions(company_id,created_at DESC);
CREATE INDEX ON company_review_decisions(user_id,created_at DESC);

-- Account lock, loss of the recruiter grant and manual suspension lead to
-- the same vacancy. Re-enabling a user never restores the old membership.
CREATE FUNCTION open_assignment_vacancy() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO handovers(company_id,former_member_id,reason)
        VALUES(NEW.company_id,NEW.id,'Cần xác minh người phụ trách mới') ON CONFLICT DO NOTHING;
    UPDATE companies SET rev=rev+1 WHERE id=NEW.company_id;
    INSERT INTO audit_entries(action,resource_type,resource_id,outcome,request_id)
        VALUES('ASSIGNMENT_ENDED','membership',NEW.id,'SUSPENDED',gen_random_uuid());
    RETURN NEW;
END $$;
CREATE TRIGGER open_assignment_vacancy AFTER UPDATE OF state ON memberships
    FOR EACH ROW WHEN (OLD.state='ACTIVE' AND NEW.state='SUSPENDED')
    EXECUTE FUNCTION open_assignment_vacancy();

CREATE OR REPLACE FUNCTION suspend_assignment() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE affected uuid;
BEGIN
    IF TG_TABLE_NAME='user_roles' THEN
        IF NOT EXISTS(SELECT FROM roles WHERE id=NEW.role_id AND code='RECRUITER') THEN RETURN NEW; END IF;
        affected:=NEW.user_id;
        UPDATE sessions SET revoked_at=now(),rev=rev+1
            WHERE user_id=affected AND active_role_id=NEW.role_id AND revoked_at IS NULL;
    ELSE
        affected:=NEW.id;
        UPDATE sessions SET revoked_at=now(),rev=rev+1 WHERE user_id=affected AND revoked_at IS NULL;
    END IF;
    UPDATE memberships SET state='SUSPENDED',ended_at=now(),rev=rev+1
        WHERE state='ACTIVE' AND recruiter_id IN (SELECT id FROM recruiter_profiles WHERE user_id=affected);
    RETURN NEW;
END $$;
CREATE TRIGGER suspend_on_revocation AFTER UPDATE OF revoked_at ON user_roles
    FOR EACH ROW WHEN (OLD.revoked_at IS NULL AND NEW.revoked_at IS NOT NULL)
    EXECUTE FUNCTION suspend_assignment();
