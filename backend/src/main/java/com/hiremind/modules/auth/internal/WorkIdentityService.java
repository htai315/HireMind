package com.hiremind.modules.auth.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import static com.hiremind.modules.auth.internal.AuthPolicy.*;

@Service
@Profile("!worker")
class WorkIdentityService implements WorkIdentity {
    private final AuthStore store;
    private final AuthBoundary boundary;
    private final AuthMail mail;
    private final JdbcTemplate db;

    WorkIdentityService(AuthStore store, AuthBoundary boundary, AuthMail mail, JdbcTemplate db) {
        this.store=store;
        this.boundary=boundary;
        this.mail=mail;
        this.db=db;
    }

    public Actor actor(String session) {
        try {
            var account=store.account(session);
            return new Actor(account.id(),account.activeRole());
        } catch (Failure e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,e.getMessage());
        }
    }

    public String normalize(String address) {
        try { return email(address); }
        catch (Failure e) { throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,e.getMessage()); }
    }

    public void send(UUID user,String email) {
        if (!boundary.allowed("work:"+user,5) || !boundary.allowed("work-mail:"+hash(email),5))
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Vui lòng thử lại sau một phút.");
        String secret=token();
        db.update("""
            UPDATE verification_tokens SET consumed_at=now(),rev=rev+1
            WHERE user_id=? AND purpose='WORK' AND consumed_at IS NULL
            """,user);
        db.update("""
            INSERT INTO verification_tokens(user_id,purpose,target_email,token_hash,expires_at)
            VALUES (?,'WORK',?,?,now()+interval '15 minutes')
            """,user,email,hash(secret));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            public void afterCommit() { mail.deliver(email,"WORK",secret); }
        });
    }

    public void confirm(UUID user,String email,String token) {
        if (token==null || !token.matches("[A-Za-z0-9_-]{43}") || db.update("""
                UPDATE verification_tokens SET consumed_at=clock_timestamp(),rev=rev+1
                WHERE user_id=? AND target_email=? AND purpose='WORK' AND token_hash=?
                  AND consumed_at IS NULL AND expires_at>clock_timestamp()
                """,user,email,hash(token))!=1)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,"Liên kết không hợp lệ hoặc đã hết hạn.");
    }
}
