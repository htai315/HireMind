package com.hiremind.modules.moderation.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import com.hiremind.modules.moderation.api.CompanyReview;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/company/accounts")
@Transactional
class AccountReviewController {
    private final CompanyReview access;
    private final WorkIdentity identity;
    private final JdbcTemplate db;

    AccountReviewController(CompanyReview access,WorkIdentity identity,JdbcTemplate db) {
        this.access=access;
        this.identity=identity;
        this.db=db;
    }

    private Actor admin(String session) {
        Actor actor=identity.actor(session);
        if (!access.canManageAccounts(actor)) throw new ResponseStatusException(FORBIDDEN);
        return actor;
    }

    record Search(String email) {}
    @PostMapping("/find")
    Map<String,Object> find(@CookieValue(value="HM_SESSION",required=false) String session,@RequestBody Search search) {
        Actor actor=admin(session);
        var row=db.queryForList("""
            SELECT u.id,u.display_name,u.state,u.rev,m.state AS membership
            FROM users u LEFT JOIN recruiter_profiles p ON p.user_id=u.id
            LEFT JOIN LATERAL (SELECT state FROM memberships WHERE recruiter_id=p.id
                ORDER BY created_at DESC LIMIT 1) m ON true
            WHERE u.email=? AND u.state IN ('ACTIVE','LOCKED') AND u.id<>?
            AND NOT EXISTS(SELECT FROM user_roles g JOIN roles r ON g.role_id=r.id
                WHERE g.user_id=u.id AND g.revoked_at IS NULL AND r.code='ADMIN')
            """,identity.normalize(search.email()),actor.id()).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        UUID user=(UUID)row.get("id");
        access.audit(actor,"LOOKUP","user",user,"ALLOWED");
        var decisions=db.queryForList("""
            SELECT action,reason,created_at::date AS date FROM company_review_decisions
            WHERE user_id=? ORDER BY created_at DESC LIMIT 10
            """,user);
        return Map.of("account",row,"decisions",decisions);
    }

    record Decision(UUID id,Long rev,Boolean lock,String reason) {}
    @PostMapping("/change")
    void change(@CookieValue(value="HM_SESSION",required=false) String session,@RequestBody Decision decision) {
        Actor actor=admin(session);
        if (actor.id().equals(decision.id())) throw new ResponseStatusException(FORBIDDEN);
        if (decision.lock()==null || decision.reason()==null || decision.reason().isBlank() || decision.reason().length()>500)
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT);
        String state=decision.lock()?"LOCKED":"ACTIVE";
        if (db.update("""
            UPDATE users u SET state=?,rev=rev+1 WHERE id=? AND rev=? AND state=? AND email_verified_at IS NOT NULL
            AND NOT EXISTS(SELECT FROM user_roles g JOIN roles r ON g.role_id=r.id
                WHERE g.user_id=u.id AND g.revoked_at IS NULL AND r.code='ADMIN')
            """,state,decision.id(),decision.rev(),decision.lock()?"ACTIVE":"LOCKED")!=1)
            throw new ResponseStatusException(CONFLICT);
        access.record(actor,null,decision.id(),state,decision.reason().strip());
        access.audit(actor,"ACCOUNT","user",decision.id(),state);
    }
}
