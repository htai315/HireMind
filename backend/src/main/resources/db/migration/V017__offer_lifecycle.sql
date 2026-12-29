CREATE TABLE offer_letters (
    file_id uuid PRIMARY KEY REFERENCES files, application_id uuid NOT NULL REFERENCES applications ON DELETE CASCADE,
    uploader uuid NOT NULL REFERENCES users, name text NOT NULL,
    UNIQUE(file_id,application_id)
);
CREATE TABLE offers (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), application_id uuid NOT NULL REFERENCES applications ON DELETE CASCADE,
    job_id uuid NOT NULL, jd_id uuid NOT NULL, version_no integer NOT NULL CHECK(version_no>0),
    state text NOT NULL CHECK(state IN ('DRAFT','SENT','ACCEPTED','DECLINED','REVOKED','EXPIRED')),
    position text NOT NULL, location text NOT NULL, compensation text NOT NULL, conditions text NOT NULL,
    start_date date NOT NULL, expires_at timestamptz NOT NULL, letter_id uuid,
    sender uuid REFERENCES users, sent_at timestamptz, responded_at timestamptz, reason text,
    rev bigint NOT NULL DEFAULT 1,
    FOREIGN KEY(application_id,job_id) REFERENCES applications(id,job_id) ON DELETE CASCADE,
    FOREIGN KEY(jd_id,job_id) REFERENCES job_versions(id,job_id),
    FOREIGN KEY(letter_id,application_id) REFERENCES offer_letters(file_id,application_id),
    UNIQUE(application_id,version_no), UNIQUE(id,application_id),
    CHECK((state='DRAFT')=(sent_at IS NULL)), CHECK((state='DRAFT')=(sender IS NULL)),
    CHECK(sent_at<expires_at),
    CHECK((state IN ('DRAFT','SENT'))=(responded_at IS NULL))
);
CREATE UNIQUE INDEX one_current_offer ON offers(application_id) WHERE state IN ('DRAFT','SENT','ACCEPTED');
CREATE INDEX offer_deadlines ON offers(expires_at) WHERE state='SENT';

CREATE TABLE offer_cancellations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), application_id uuid NOT NULL, offer_id uuid NOT NULL,
    creator uuid NOT NULL REFERENCES users, proposer text NOT NULL CHECK(proposer IN ('CANDIDATE','RECRUITER')),
    reason text NOT NULL, reply text, created_at timestamptz NOT NULL DEFAULT now(),
    due_at timestamptz NOT NULL DEFAULT now()+interval '72 hours',
    state text NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','UNDER_REVIEW','CONFIRMED','WITHDRAWN','RESOLVED')),
    resolution text CHECK(resolution IN ('CANCEL','KEEP','WITHDRAW')), rev bigint NOT NULL DEFAULT 1,
    FOREIGN KEY(offer_id,application_id) REFERENCES offers(id,application_id) ON DELETE CASCADE,
    CHECK((state='RESOLVED')=(resolution IS NOT NULL))
);
CREATE UNIQUE INDEX one_pending_cancellation ON offer_cancellations(application_id) WHERE state IN ('PENDING','UNDER_REVIEW');
CREATE INDEX cancellation_deadlines ON offer_cancellations(due_at) WHERE state='PENDING';
CREATE TABLE offer_cases (
    request_id uuid PRIMARY KEY REFERENCES offer_cancellations ON DELETE CASCADE,
    cause text NOT NULL CHECK(cause IN ('DISPUTE','TIMEOUT')),
    opened_at timestamptz NOT NULL DEFAULT now(), withdrawal_requested_at timestamptz,
    reviewer uuid REFERENCES users, finding text, candidate_view text, company_view text, resolved_at timestamptz
);
ALTER TABLE command_receipts ADD COLUMN offer_result jsonb;

CREATE FUNCTION protect_sent_offer() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.state<>'DRAFT' AND (OLD.state<>'SENT' OR NEW.state NOT IN ('ACCEPTED','DECLINED','REVOKED','EXPIRED')
        OR (NEW.id,NEW.application_id,NEW.job_id,NEW.jd_id,NEW.version_no,NEW.position,NEW.location,NEW.compensation,
            NEW.conditions,NEW.start_date,NEW.expires_at,NEW.letter_id,NEW.sender,NEW.sent_at)
        IS DISTINCT FROM (OLD.id,OLD.application_id,OLD.job_id,OLD.jd_id,OLD.version_no,OLD.position,OLD.location,OLD.compensation,
            OLD.conditions,OLD.start_date,OLD.expires_at,OLD.letter_id,OLD.sender,OLD.sent_at))
    THEN RAISE EXCEPTION 'Published offer is immutable'; END IF;
    IF OLD.state='SENT' AND ((NEW.state='EXPIRED') IS DISTINCT FROM (NEW.responded_at>=OLD.expires_at))
    THEN RAISE EXCEPTION 'Invalid response time'; END IF;
    NEW.rev:=OLD.rev+1;
    RETURN NEW;
END $$;
CREATE TRIGGER protect_sent_offer BEFORE UPDATE ON offers FOR EACH ROW EXECUTE FUNCTION protect_sent_offer();

-- Check the final application and latest published offer together, after both have been written.
CREATE FUNCTION check_offer_pair() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE app uuid; phase text; latest text; pending boolean; cancelled boolean;
BEGIN
    IF TG_TABLE_NAME='applications' THEN app:=NEW.id;
    ELSE app:=coalesce(NEW.application_id,OLD.application_id); END IF;
    SELECT state INTO phase FROM applications WHERE id=app;
    IF NOT FOUND THEN RETURN NULL; END IF;
    SELECT state INTO latest FROM offers WHERE application_id=app AND state<>'DRAFT' ORDER BY version_no DESC LIMIT 1;
    SELECT EXISTS(SELECT FROM offer_cancellations WHERE application_id=app AND state IN ('PENDING','UNDER_REVIEW')),
           EXISTS(SELECT FROM offer_cancellations WHERE application_id=app AND (state='CONFIRMED' OR resolution='CANCEL'))
           INTO pending,cancelled;
    IF (phase='OFFERED') IS DISTINCT FROM coalesce(latest='SENT',false)
       OR (phase='OFFER_DECLINED') IS DISTINCT FROM coalesce(latest='DECLINED',false)
       OR (phase IN ('OFFER_ACCEPTED','HIRED','CANCELLED_AFTER_ACCEPTANCE')) IS DISTINCT FROM coalesce(latest='ACCEPTED',false)
       OR (phase='OFFER_REVIEW' AND NOT coalesce(latest IN ('EXPIRED','REVOKED'),false))
       OR (phase='CANCELLED_AFTER_ACCEPTANCE') IS DISTINCT FROM cancelled
       OR (pending AND phase<>'OFFER_ACCEPTED')
    THEN RAISE EXCEPTION 'Application and offer are inconsistent'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER application_offer_pair AFTER INSERT OR UPDATE OF state ON applications
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_offer_pair();
CREATE CONSTRAINT TRIGGER published_offer_pair AFTER INSERT OR UPDATE OR DELETE ON offers
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_offer_pair();
CREATE CONSTRAINT TRIGGER cancellation_offer_pair AFTER INSERT OR UPDATE OR DELETE ON offer_cancellations
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_offer_pair();
