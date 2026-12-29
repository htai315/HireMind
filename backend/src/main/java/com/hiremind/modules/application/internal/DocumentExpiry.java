package com.hiremind.modules.application.internal;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("worker")
class DocumentExpiry {
    private final JdbcTemplate db;
    DocumentExpiry(JdbcTemplate db) { this.db=db; }

    @Scheduled(fixedDelay=30000)
    @Transactional
    void expire() {
        // Serialize with withdrawals and responses. Passing a deadline never rejects the application.
        db.update("""
            WITH locked AS (
                SELECT a.id FROM applications a WHERE a.closed_at IS NULL AND EXISTS (
                    SELECT FROM document_requests WHERE application_id=a.id AND state='PENDING' AND due_at<=now()
                ) ORDER BY a.id LIMIT 100 FOR UPDATE SKIP LOCKED
            ), expired AS (
                UPDATE document_requests SET state='EXPIRED',rev=rev+1
                WHERE application_id IN (SELECT id FROM locked) AND state='PENDING' AND due_at<=now()
                RETURNING application_id
            )
            UPDATE applications a SET rev=rev+1,waiting_on=CASE WHEN EXISTS(
                SELECT FROM document_requests WHERE application_id=a.id AND state='PENDING' AND due_at>now()
                UNION ALL SELECT FROM job_change_acknowledgements WHERE application_id=a.id AND state='PENDING'
            ) THEN 'CANDIDATE' ELSE 'RECRUITER' END
            WHERE a.id IN (SELECT application_id FROM expired)
            """);
    }
}
