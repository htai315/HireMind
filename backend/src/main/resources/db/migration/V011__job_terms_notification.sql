-- V010 inserts one proposal per affected application and published version.
-- Put its notification in the same transaction. The parent trigger advances rev next.
CREATE FUNCTION notify_changed_terms() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE envelope uuid; current_step text; revision bigint; version_label integer;
BEGIN
    SELECT state,rev+1 INTO STRICT current_step,revision FROM applications
        WHERE id=NEW.application_id AND closed_at IS NULL FOR UPDATE;
    SELECT version_no INTO STRICT version_label FROM job_versions WHERE id=NEW.proposed_version_id;
    INSERT INTO application_history(application_id,seq,event_type,from_state,to_state,public_message)
        SELECT NEW.application_id,coalesce(max(seq),0)+1,'TermsProposed',current_step,current_step,
            'Đề nghị xem điều kiện JD v'||version_label
        FROM application_history WHERE application_id=NEW.application_id;
    INSERT INTO outbox_events(event_type,aggregate_type,aggregate_id,aggregate_rev,event_key,payload)
        VALUES ('TermsProposed','Application',NEW.application_id,revision,'TermsProposed:'||NEW.id,
            jsonb_build_object('id',NEW.application_id,'proposal',NEW.id)) RETURNING id INTO envelope;
    INSERT INTO outbox_deliveries(event_id,consumer) VALUES (envelope,'Notification');
    RETURN NEW;
END $$;
CREATE TRIGGER notify_changed_terms AFTER INSERT ON job_change_acknowledgements
    FOR EACH ROW WHEN (NEW.state='PENDING') EXECUTE FUNCTION notify_changed_terms();
