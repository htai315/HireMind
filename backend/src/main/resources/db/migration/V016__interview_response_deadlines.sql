ALTER TABLE interview_slots ADD COLUMN reply_by timestamptz CHECK(reply_by<=starts_at);
CREATE TABLE interview_reminder_preferences (
    user_id uuid PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    day_before boolean NOT NULL, hour_before boolean NOT NULL
);

-- Re-evaluate even when a document expires or a new JD is proposed during an interview.
CREATE FUNCTION keep_interview_waiting_on() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.state='INTERVIEW_SCHEDULED' AND EXISTS (
        SELECT FROM interview_slots s LEFT JOIN reschedule_requests r ON r.slot_id=s.id AND r.status='PENDING'
        WHERE s.application_id=NEW.id AND s.active AND
            ((s.status IN ('PENDING_CONFIRMATION','RECONFIRM') AND NOT s.candidate_ok) OR r.proposer='RECRUITER')
    ) THEN
        NEW.waiting_on:='CANDIDATE';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER keep_interview_waiting_on BEFORE UPDATE OF waiting_on ON applications
    FOR EACH ROW EXECUTE FUNCTION keep_interview_waiting_on();
