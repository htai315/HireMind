CREATE TABLE notification_settings (
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    role text NOT NULL CHECK(role IN ('CANDIDATE','RECRUITER')),
    email_enabled boolean NOT NULL, PRIMARY KEY(user_id,role)
);
CREATE TABLE notifications (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    role text NOT NULL CHECK(role IN ('CANDIDATE','RECRUITER')),
    application_id uuid NOT NULL REFERENCES applications ON DELETE CASCADE,
    event_key text NOT NULL, event_type text NOT NULL,
    slot_id uuid REFERENCES interview_slots ON DELETE CASCADE, hours_before integer,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), read_at timestamptz,
    delivery_key uuid NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    mail_state text NOT NULL DEFAULT 'PENDING' CHECK(mail_state IN ('PENDING','SENDING','SENT','SKIPPED','UNKNOWN','FAILED')),
    attempts integer NOT NULL DEFAULT 0, next_attempt timestamptz NOT NULL DEFAULT now(), attempted_at timestamptz,
    CHECK((slot_id IS NULL)=(hours_before IS NULL)), UNIQUE(user_id,role,event_key)
);
CREATE INDEX notification_inbox ON notifications(user_id,role,id DESC);
CREATE INDEX notification_due ON notifications(next_attempt) WHERE mail_state='PENDING';

-- Earlier pending events can be read in the inbox. Never email the old backlog on upgrade.
ALTER TABLE outbox_events ADD COLUMN notify_email boolean NOT NULL DEFAULT false;
ALTER TABLE outbox_events ALTER COLUMN notify_email SET DEFAULT true;

CREATE VIEW notification_recipients AS
SELECT a.id AS application_id,v.user_id,v.role,a.closed_at IS NOT NULL AS closed
FROM applications a JOIN readable_submissions s ON s.id=a.id
LEFT JOIN closed_application_log l ON l.id=a.id
CROSS JOIN LATERAL (VALUES (s.applicant,'CANDIDATE'),(coalesce(s.recruiter,l.recruiter),'RECRUITER')) v(user_id,role)
JOIN users u ON u.id=v.user_id AND u.state='ACTIVE' AND u.email_verified_at IS NOT NULL
WHERE EXISTS(SELECT FROM user_roles ur JOIN roles r ON r.id=ur.role_id WHERE ur.user_id=v.user_id AND ur.revoked_at IS NULL AND r.code=v.role);

CREATE VIEW visible_notifications AS
SELECT n.*,r.closed,coalesce(p.email_enabled,true) AS email_enabled
FROM notifications n JOIN notification_recipients r USING(application_id,user_id,role)
LEFT JOIN notification_settings p USING(user_id,role)
LEFT JOIN interview_reminder_preferences pref ON pref.user_id=n.user_id
WHERE n.slot_id IS NULL OR (
    coalesce(CASE WHEN n.hours_before=24 THEN pref.day_before ELSE pref.hour_before END,true)
    AND EXISTS(SELECT FROM current_interview_reminders m WHERE m.slot_id=n.slot_id AND m.hours_before=n.hours_before)
);
