-- Every published time has its own id. A stale link never becomes the next slot.
CREATE TABLE interview_slots (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id uuid NOT NULL REFERENCES applications ON DELETE CASCADE,
    job_id uuid NOT NULL, jd_id uuid NOT NULL,
    round_no integer NOT NULL CHECK(round_no>0), version_no integer NOT NULL CHECK(version_no>0),
    previous_state text NOT NULL CHECK(previous_state IN ('SHORTLISTED','INTERVIEWED')),
    topic text NOT NULL, mode text NOT NULL CHECK(mode IN ('ONLINE','ONSITE')), place text NOT NULL,
    starts_at timestamptz NOT NULL, zone text NOT NULL,
    minutes integer NOT NULL CHECK(minutes BETWEEN 1 AND 1440),
    status text NOT NULL CHECK(status IN ('PENDING_CONFIRMATION','CONFIRMED','RESCHEDULE_REQUESTED',
        'RECONFIRM','SUPERSEDED','CANCELLED','DECLINED','EXPIRED','COMPLETED','NO_SHOW')),
    active boolean GENERATED ALWAYS AS (status IN ('PENDING_CONFIRMATION','CONFIRMED','RESCHEDULE_REQUESTED','RECONFIRM')) STORED,
    candidate_ok boolean NOT NULL DEFAULT false, recruiter_ok boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), confirmed_at timestamptz,
    private_note text, published_feedback text, assessment jsonb,
    CHECK(status<>'CONFIRMED' OR (candidate_ok AND recruiter_ok AND confirmed_at IS NOT NULL)),
    FOREIGN KEY(application_id,job_id) REFERENCES applications(id,job_id) ON DELETE CASCADE,
    FOREIGN KEY(jd_id,job_id) REFERENCES job_versions(id,job_id),
    UNIQUE(application_id,round_no,version_no)
);
CREATE UNIQUE INDEX interview_active ON interview_slots(application_id) WHERE active;
CREATE INDEX interview_calendar ON interview_slots(starts_at) WHERE active;

CREATE TABLE reschedule_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    slot_id uuid NOT NULL REFERENCES interview_slots ON DELETE CASCADE,
    actor_id uuid NOT NULL REFERENCES users,
    proposer text NOT NULL CHECK(proposer IN ('CANDIDATE','RECRUITER')),
    proposed_at timestamptz NOT NULL, zone text NOT NULL, reason text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), due_at timestamptz NOT NULL,
    status text NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','ACCEPTED','DECLINED','CANCELLED','EXPIRED')),
    resolved_at timestamptz,
    CHECK(due_at<=proposed_at),
    CHECK((status='PENDING')=(resolved_at IS NULL))
);
CREATE UNIQUE INDEX one_pending_change ON reschedule_requests(slot_id) WHERE status='PENDING';
CREATE INDEX change_deadline ON reschedule_requests(due_at) WHERE status='PENDING';

CREATE TABLE interview_reminders (
    slot_id uuid NOT NULL REFERENCES interview_slots ON DELETE CASCADE,
    hours_before integer NOT NULL CHECK(hours_before IN (1,24)),
    due_at timestamptz NOT NULL, PRIMARY KEY(slot_id,hours_before)
);

-- In-app reminders are evaluated at read time so an invalidated version cannot be delivered.
CREATE VIEW current_interview_reminders AS
SELECT r.*,s.application_id FROM interview_reminders r JOIN interview_slots s ON s.id=r.slot_id
JOIN readable_submissions a ON a.id=s.application_id
WHERE s.status='CONFIRMED' AND a.state='INTERVIEW_SCHEDULED' AND a.recruiter IS NOT NULL
  AND r.due_at<=now() AND s.starts_at>now();

CREATE FUNCTION cancel_interview_on_close() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE reschedule_requests SET status='CANCELLED',resolved_at=clock_timestamp()
    WHERE status='PENDING' AND slot_id IN (SELECT id FROM interview_slots WHERE application_id=NEW.id AND active);
    DELETE FROM interview_reminders WHERE slot_id IN (SELECT id FROM interview_slots WHERE application_id=NEW.id);
    UPDATE interview_slots SET status='CANCELLED' WHERE application_id=NEW.id AND active;
    RETURN NEW;
END $$;
CREATE TRIGGER cancel_interview_on_close AFTER UPDATE OF closed_at ON applications
    FOR EACH ROW WHEN (OLD.closed_at IS NULL AND NEW.closed_at IS NOT NULL)
    EXECUTE FUNCTION cancel_interview_on_close();
