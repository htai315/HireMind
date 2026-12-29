package com.hiremind.modules.application.internal;

import com.hiremind.modules.offer.api.OfferBook;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("worker")
class OfferExpiry {
    private final JdbcTemplate db;
    private final OfferBook book;
    private final ApplicationEvents events;
    OfferExpiry(JdbcTemplate db,OfferBook book,ApplicationEvents events){
        this.db=db;this.book=book;this.events=events;
    }

    @Scheduled(fixedDelay=15000)
    @Transactional
    void expire(){
        var ids=db.queryForList("""
            SELECT id FROM applications WHERE closed_at IS NULL AND id IN (
                SELECT application_id FROM offers WHERE state='SENT' AND expires_at<=now()
                UNION SELECT application_id FROM offer_cancellations WHERE state='PENDING' AND due_at<=now()
            ) ORDER BY id LIMIT 100 FOR UPDATE SKIP LOCKED
            """,UUID.class);
        for(UUID app:ids){
            var change=book.expire(app);
            if(change!=null)events.step(null,app,change.event(),change.target(),change.message(),true);
        }
    }
}
