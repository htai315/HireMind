package com.hiremind.modules.application.internal;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class ApplicationEvents {
    private final JdbcTemplate db;
    ApplicationEvents(JdbcTemplate db){this.db=db;}

    long step(UUID actor,UUID id,String event,String target,String message,boolean notify) {
        String from=db.queryForObject("SELECT state FROM applications WHERE id=?",String.class,id);
        String to=target==null?from:target;
        boolean closed=Set.of("WITHDRAWN","REJECTED","OFFER_DECLINED","CANCELLED_AFTER_ACCEPTANCE","HIRED").contains(to);
        long rev=db.queryForObject("""
            UPDATE applications SET state=?,rev=rev+1,last_event_at=clock_timestamp(),
                closed_at=CASE WHEN ? THEN clock_timestamp() ELSE NULL END,
                waiting_on=CASE WHEN ? THEN 'NONE' WHEN ?='OFFERED' THEN 'CANDIDATE'
                WHEN EXISTS(SELECT FROM offer_cancellations WHERE application_id=applications.id AND state='UNDER_REVIEW') THEN 'SUPPORT'
                WHEN EXISTS(SELECT FROM offer_cancellations WHERE application_id=applications.id AND state='PENDING' AND proposer='RECRUITER')
                THEN 'CANDIDATE' WHEN EXISTS (
                  SELECT FROM job_change_acknowledgements WHERE application_id=? AND state='PENDING'
                  UNION ALL SELECT FROM document_requests WHERE application_id=? AND state='PENDING' AND due_at>clock_timestamp()
                ) THEN 'CANDIDATE' ELSE 'RECRUITER' END
            WHERE id=? AND closed_at IS NULL RETURNING rev
            """,Long.class,to,closed,closed,to,id,id,id);
        db.update("""
            INSERT INTO application_history(application_id,seq,actor_id,event_type,from_state,to_state,public_message)
            SELECT ?,coalesce(max(seq),0)+1,?,?,?,?,? FROM application_history WHERE application_id=?
            """,id,actor,event,from,to,message,id);
        audit(actor,id,event,UUID.randomUUID());
        if(notify) emit(event,"Application",id,rev,"Notification","Analytics");
        return rev;
    }

    void audit(UUID user,UUID id,String action,UUID key) {
        db.update("""
            INSERT INTO audit_entries(actor_id,action,resource_type,resource_id,outcome,request_id)
            VALUES (?,?,'application',?,'SUCCESS',?)
            """,user,action,id,key);
    }

    void emit(String event,String type,UUID resource,long rev,String... consumers) {
        UUID envelope=db.queryForObject("""
            INSERT INTO outbox_events(event_type,aggregate_type,aggregate_id,aggregate_rev,event_key,payload)
            VALUES (?,?,?,?,?,jsonb_build_object('id',?::uuid)) RETURNING id
            """,UUID.class,event,type,resource,rev,event+":"+resource+":"+rev,resource);
        for (String consumer:consumers)
            db.update("INSERT INTO outbox_deliveries(event_id,consumer) VALUES (?,?)",envelope,consumer);
    }
}
