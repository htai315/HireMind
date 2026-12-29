package com.hiremind.modules.application.internal;

import com.hiremind.modules.interview.api.InterviewBook;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("worker")
class InterviewExpiry {
    private final JdbcTemplate db;
    private final InterviewBook book;
    private final ApplicationEvents events;

    InterviewExpiry(JdbcTemplate db,InterviewBook book,ApplicationEvents events) {
        this.db=db;this.book=book;this.events=events;
    }

    @Scheduled(fixedDelay=15000)
    @Transactional
    void expire() {
        var ids=db.queryForList("""
            SELECT a.id FROM applications a JOIN interview_slots s ON s.application_id=a.id AND s.active
            LEFT JOIN reschedule_requests p ON p.slot_id=s.id AND p.status='PENDING'
            WHERE a.state='INTERVIEW_SCHEDULED' AND s.status<>'CONFIRMED'
              AND coalesce(p.due_at,CASE WHEN s.status='PENDING_CONFIRMATION' THEN s.reply_by END,s.starts_at)<=now()
            ORDER BY a.id LIMIT 100 FOR UPDATE OF a SKIP LOCKED
            """,UUID.class);
        for(var id:ids) {
            var transition=book.expire(id);
            if(transition!=null)events.step(null,id,transition.event(),transition.state(),transition.message(),true);
        }
    }
}
