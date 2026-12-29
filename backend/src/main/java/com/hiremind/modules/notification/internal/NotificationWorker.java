package com.hiremind.modules.notification.internal;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@Profile("worker")
class NotificationWorker {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final JavaMailSender sender;
    private final boolean enabled;
    NotificationWorker(JdbcTemplate db,TransactionTemplate tx,JavaMailSender sender,
                       @Value("${spring.mail.host:}") String host){
        this.db=db;this.tx=tx;this.sender=sender;this.enabled="mailpit".equals(host);
    }

    @Scheduled(fixedDelay=1300)
    void collect(){
        tx.executeWithoutResult(status->{
            db.update("""
                WITH pending AS MATERIALIZED (
                    SELECT d.id,e.aggregate_id,e.event_type,e.event_key,e.notify_email,e.created_at
                    FROM outbox_deliveries d JOIN outbox_events e ON e.id=d.event_id
                    WHERE d.consumer='Notification' AND d.state='PENDING' AND e.aggregate_type='Application'
                      AND d.next_run_at<=now()
                    ORDER BY e.created_at,e.aggregate_rev LIMIT 100 FOR UPDATE OF d SKIP LOCKED
                ), written AS (
                    INSERT INTO notifications(user_id,role,application_id,event_key,event_type,created_at,mail_state)
                    SELECT r.user_id,r.role,p.aggregate_id,p.event_key,p.event_type,p.created_at,
                        CASE WHEN p.notify_email AND coalesce(s.email_enabled,true) THEN 'PENDING' ELSE 'SKIPPED' END
                    FROM pending p JOIN notification_recipients r ON r.application_id=p.aggregate_id
                    LEFT JOIN notification_settings s ON s.user_id=r.user_id AND s.role=r.role
                    ORDER BY p.created_at ON CONFLICT(user_id,role,event_key) DO NOTHING
                )
                UPDATE outbox_deliveries SET state='SUCCESS',attempts=attempts+1,completed_at=clock_timestamp(),rev=rev+1
                WHERE id IN (SELECT id FROM pending)
                """);
            db.update("""
                INSERT INTO notifications(user_id,role,application_id,event_key,event_type,slot_id,hours_before,mail_state)
                SELECT r.user_id,r.role,m.application_id,'InterviewReminder:'||m.slot_id||':'||m.hours_before,
                    'InterviewReminder',m.slot_id,m.hours_before,
                    CASE WHEN coalesce(p.email_enabled,true) THEN 'PENDING' ELSE 'SKIPPED' END
                FROM current_interview_reminders m JOIN notification_recipients r ON r.application_id=m.application_id
                LEFT JOIN interview_reminder_preferences pref ON pref.user_id=r.user_id
                LEFT JOIN notification_settings p ON p.user_id=r.user_id AND p.role=r.role
                WHERE coalesce(CASE WHEN m.hours_before=24 THEN pref.day_before ELSE pref.hour_before END,true)
                  AND m.hours_before=(SELECT min(h.hours_before) FROM current_interview_reminders h WHERE h.slot_id=m.slot_id)
                ON CONFLICT(user_id,role,event_key) DO NOTHING
                """);
        });
    }

    // Claim in a separate transaction. Never blindly retry an ambiguous SMTP outcome.
    @Scheduled(fixedDelay=1500)
    void mail(){
        if(!enabled)return;
        db.update("UPDATE notifications SET mail_state='UNKNOWN' WHERE mail_state='SENDING' AND attempted_at<now()-interval '2 minutes'");
        for(int i=0;i<12;i++){
            var claimed=db.queryForList("""
                UPDATE notifications SET mail_state='SENDING',attempts=attempts+1,attempted_at=clock_timestamp()
                WHERE id=(SELECT id FROM notifications WHERE mail_state='PENDING' AND next_attempt<=now()
                    ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING id
                """,Long.class);
            if(claimed.isEmpty())return;
            Long id=claimed.get(0);
            var rows=db.queryForList("""
                SELECT u.email,n.delivery_key,n.event_type FROM visible_notifications n JOIN users u ON u.id=n.user_id
                WHERE n.id=? AND n.email_enabled AND n.mail_state='SENDING'
                """,id);
            if(rows.isEmpty()){
                db.update("UPDATE notifications SET mail_state='SKIPPED' WHERE id=?",id);
                continue;
            }
            var row=rows.get(0);
            try{
                var mail=sender.createMimeMessage();
                var helper=new MimeMessageHelper(mail,"UTF-8");
                helper.setFrom("notifications@hiremind.test");
                helper.setTo((String)row.get("email"));
                helper.setSubject("HireMind · "+NotificationText.label((String)row.get("event_type")));
                helper.setText("Bạn có cập nhật tuyển dụng. Đăng nhập HireMind và mở Thông báo để kiểm tra trạng thái mới nhất.");
                mail.setHeader("X-HireMind-Delivery",row.get("delivery_key").toString());
                sender.send(mail);
                db.update("UPDATE notifications SET mail_state='SENT' WHERE id=?",id);
            }catch(Exception failure){
                boolean unavailable=false;
                for(Throwable cause=failure;cause!=null;cause=cause.getCause())
                    if(cause instanceof java.net.ConnectException || cause instanceof java.net.UnknownHostException)unavailable=true;
                if(unavailable)db.update("""
                    UPDATE notifications SET mail_state=CASE WHEN attempts<3 THEN 'PENDING' ELSE 'FAILED' END,
                        next_attempt=now()+interval '30 seconds' WHERE id=?
                    """,id);
                else db.update("UPDATE notifications SET mail_state='UNKNOWN' WHERE id=?",id);
            }
        }
    }
}
