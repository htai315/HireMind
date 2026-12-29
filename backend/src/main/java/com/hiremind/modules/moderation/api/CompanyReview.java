package com.hiremind.modules.moderation.api;

import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.FORBIDDEN;

@Service
public class CompanyReview {
    private final JdbcTemplate db;
    public CompanyReview(JdbcTemplate db) { this.db=db; }

    public boolean canManageAccounts(Actor actor) {
        return actor.role().equals("ADMIN") && !db.queryForList("""
            SELECT id FROM admin_permissions WHERE user_id=? AND permission='ACCOUNT_REVIEW'
            AND revoked_at IS NULL FOR SHARE
            """,actor.id()).isEmpty();
    }

    public void record(Actor actor,UUID company,UUID user,String action,String reason) {
        db.update("""
            INSERT INTO company_review_decisions(reviewer_id,company_id,user_id,action,reason)
            VALUES (?,?,?,?,?)
            """,actor.id(),company,user,action,reason);
    }

    public boolean canReview(Actor actor) {
        return actor.role().equals("ADMIN") && !db.queryForList("""
                SELECT id FROM admin_permissions WHERE user_id=? AND permission='COMPANY_REVIEW'
                AND revoked_at IS NULL FOR SHARE
                """,actor.id()).isEmpty();
    }

    public void require(Actor actor) {
        if (!canReview(actor))
            throw new ResponseStatusException(FORBIDDEN,"Cần quyền kiểm duyệt doanh nghiệp.");
    }

    public void independent(Actor actor,UUID company) {
        require(actor);
        if (db.queryForObject("""
                SELECT EXISTS(SELECT FROM memberships m JOIN recruiter_profiles p ON p.id=m.recruiter_id
                    WHERE m.company_id=? AND p.user_id=?
                    UNION ALL SELECT FROM handovers h JOIN recruiter_profiles p ON p.id=h.successor_id
                    WHERE h.company_id=? AND p.user_id=? AND h.state IN ('PENDING','UNDER_REVIEW'))
                """,Boolean.class,company,actor.id(),company,actor.id()))
            throw new ResponseStatusException(FORBIDDEN,"Cần một quản trị viên độc lập.");
    }

    public void audit(Actor actor,String action,String type,UUID resource,String outcome) {
        db.update("""
            INSERT INTO audit_entries(actor_id,action,resource_type,resource_id,outcome,request_id)
            VALUES(?,?,?,?,?,gen_random_uuid())
            """,actor.id(),action,type,resource,outcome);
    }
}
