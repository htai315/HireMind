package com.hiremind.modules.recruiter.api;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import com.hiremind.modules.storage.api.VerificationFiles;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("!worker")
public class Assignments {
    private final JdbcTemplate db;
    private final WorkIdentity identity;
    private final VerificationFiles files;

    public Assignments(JdbcTemplate db,WorkIdentity identity,VerificationFiles files) {
        this.db=db;
        this.identity=identity;
        this.files=files;
    }

    public static void check(boolean ok) {
        if (!ok) throw new ResponseStatusException(CONFLICT,"Trạng thái đã thay đổi hoặc chưa đủ điều kiện. Hãy tải lại.");
    }

    public static String field(String text,int max) {
        if (text==null || text.isBlank() || text.length()>max || text.indexOf(0)>=0)
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Kiểm tra các trường bắt buộc và độ dài.");
        return text.strip();
    }

    public void recruiter(Actor actor) {
        if (!actor.role().equals("RECRUITER"))
            throw new ResponseStatusException(FORBIDDEN,"Hãy chuyển sang không gian tuyển dụng.");
    }

    public Map<String,Object> profile(Actor actor) {
        recruiter(actor);
        return db.queryForList("""
            SELECT id,work_email,title,phone,verified_at IS NOT NULL AS verified,rev
            FROM recruiter_profiles WHERE user_id=? FOR UPDATE
            """,actor.id()).stream().findFirst().orElse(Map.of());
    }

    public record Profile(String email,String title,String phone,Long rev) {}
    public void save(Actor actor, Profile input) {
        var p=profile(actor);
        String email=identity.normalize(input.email());
        String title=field(input.title(),100);
        String phone=field(input.phone(),40);
        boolean changed=!email.equals(p.get("work_email"));
        if (p.isEmpty()) {
            db.update("INSERT INTO recruiter_profiles(user_id,work_email,title,phone) VALUES (?,?,?,?)",
                actor.id(),email,title,phone);
        } else {
            if (changed && occupied((UUID)p.get("id")))
                throw new ResponseStatusException(CONFLICT,"Cần xử lý tư cách hoặc bàn giao trước khi đổi email.");
            check(db.update("""
                UPDATE recruiter_profiles SET work_email=?,title=?,phone=?,rev=rev+1,
                    verified_at=CASE WHEN work_email=? THEN verified_at END WHERE user_id=? AND rev=?
                """,email,title,phone,email,actor.id(),input.rev())==1);
        }
        if (changed || !Boolean.TRUE.equals(p.get("verified"))) identity.send(actor.id(),email);
    }

    public void confirm(Actor actor,String token) {
        var p=profile(actor);
        check(!p.isEmpty());
        identity.confirm(actor.id(),(String)p.get("work_email"),token);
        check(db.update("""
            UPDATE recruiter_profiles SET verified_at=now(),rev=rev+1 WHERE user_id=? AND verified_at IS NULL
            """,actor.id())==1);
    }

    public UUID verified(Actor actor) {
        var p=profile(actor);
        if (!Boolean.TRUE.equals(p.get("verified")))
            throw new ResponseStatusException(FORBIDDEN,"Cần xác minh email công việc trước.");
        return (UUID)p.get("id");
    }

    private boolean occupied(UUID profile) {
        return db.queryForObject("""
            SELECT EXISTS(SELECT FROM memberships WHERE recruiter_id=? AND state IN ('PENDING','ACTIVE')
                UNION ALL SELECT FROM handovers WHERE successor_id=? AND state IN ('PENDING','UNDER_REVIEW'))
            """,Boolean.class,profile,profile);
    }

    public void register(UUID company, UUID profile) {
        check(!occupied(profile));
        db.update("INSERT INTO memberships(company_id,recruiter_id) VALUES (?,?)",company,profile);
    }

    public UUID member(Actor actor,UUID company,boolean pending) {
        UUID profile=verified(actor);
        return db.queryForList("""
            SELECT m.id FROM memberships m JOIN companies c ON m.company_id=c.id
            WHERE m.recruiter_id=? AND m.company_id=? AND c.operation='ACTIVE'
              AND (m.state='ACTIVE' OR (? AND m.state='PENDING')) FOR UPDATE OF m
            """,UUID.class,profile,company,pending).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(FORBIDDEN,"Bạn không còn quyền với công ty này."));
    }

    // Even a closed personal application disqualifies a sole representative under P55.
    private void eligible(UUID company,UUID profile) {
        var users=db.queryForList("""
            SELECT p.user_id FROM eligible_recruiters p WHERE p.id=? FOR SHARE
            """,UUID.class,profile);
        check(users.size()==1);
        check(!db.queryForObject("""
                SELECT EXISTS(SELECT FROM applications a JOIN jobs j ON j.id=a.job_id
                    JOIN candidates c ON c.id=a.candidate_id WHERE c.user_id=? AND j.company_id=?)
                """,Boolean.class,users.get(0),company));
    }

    public void activate(UUID company,UUID submitter) {
        UUID profile=db.queryForObject("SELECT id FROM recruiter_profiles WHERE user_id=?",UUID.class,submitter);
        eligible(company,profile);
        check(db.update("""
            UPDATE memberships SET state='ACTIVE',rev=rev+1
            WHERE company_id=? AND recruiter_id=? AND state IN ('PENDING','ACTIVE')
            """,company,profile)==1);
    }

    public UUID invite(Actor owner,UUID company,String address,String reason) {
        UUID member=member(owner,company,false);
        var next=db.queryForList("SELECT id FROM eligible_recruiters WHERE work_email=? FOR UPDATE",
            UUID.class,identity.normalize(address));
        if (next.isEmpty() || occupied(next.get(0)))
            throw new ResponseStatusException(CONFLICT,"Người nhận cần có hồ sơ đã xác minh và chưa phụ trách công ty.");
        return db.queryForObject("""
            INSERT INTO handovers(company_id,former_member_id,successor_id,reason) VALUES(?,?,?,?) RETURNING id
            """,UUID.class,company,member,next.get(0),field(reason,500));
    }

    public UUID claim(Actor actor,UUID company,String basis,MultipartFile pdf) {
        UUID profile=verified(actor);
        // Only the designated successor, or an applicant for a vacant assignment, may attach proof.
        var rows=db.queryForList("""
            SELECT id FROM handovers WHERE company_id=? AND state='PENDING'
            AND (successor_id=? OR (successor_id IS NULL AND NOT EXISTS (
                SELECT FROM memberships WHERE company_id=? AND state='ACTIVE'))) FOR UPDATE
            """,UUID.class,company,profile,company);
        check(rows.size()==1);
        check(!db.queryForObject("""
            SELECT EXISTS(SELECT FROM memberships WHERE recruiter_id=? AND
              (state IN ('ACTIVE','PENDING') OR (state='SUSPENDED' AND company_id=?)))
            """,Boolean.class,profile,company));
        UUID id=rows.get(0);
        db.update("UPDATE handovers SET state='UNDER_REVIEW',successor_id=?,rev=rev+1 WHERE id=?",profile,id);
        db.update("INSERT INTO handover_proofs(handover_id,file_id,basis) VALUES (?,?,?)",
            id,files.attach(actor.id(),pdf),field(basis,500));
        return id;
    }

    public void decide(Actor admin,UUID company,UUID id,boolean approve,String reason) {
        var rows=db.queryForList("""
            SELECT h.former_member_id,h.successor_id,h.state,m.state AS former_state
            FROM handovers h JOIN memberships m ON h.former_member_id=m.id
            WHERE h.company_id=? AND h.id=? AND h.state IN ('PENDING','UNDER_REVIEW') FOR UPDATE
            """,company,id);
        check(rows.size()==1);
        var h=rows.get(0);
        UUID former=(UUID)h.get("former_member_id");
        UUID next=(UUID)h.get("successor_id");
        if (approve) {
            check("UNDER_REVIEW".equals(h.get("state")));
            check(db.queryForObject("""
                SELECT EXISTS(SELECT FROM handover_proofs d JOIN files f ON d.file_id=f.id
                    JOIN recruiter_profiles p ON p.user_id=f.owner_id
                    WHERE d.handover_id=? AND p.id=? AND f.state='READY' AND f.deleted_at IS NULL)
                """,Boolean.class,id,next));
            eligible(company,next);
            check(db.update("""
                UPDATE memberships SET state='REVOKED',ended_at=coalesce(ended_at,now()),rev=rev+1
                WHERE id=? AND state IN ('ACTIVE','SUSPENDED') AND recruiter_id<>?
                """,former,next)==1);
            db.update("INSERT INTO memberships(company_id,recruiter_id,state) VALUES (?,?,'ACTIVE')",company,next);
        } else check(next!=null);
        db.update("""
            UPDATE handovers SET reviewer_id=?,state=?,closed_at=now(),rev=rev+1 WHERE id=?
            """,admin.id(),approve?"APPROVED":"REJECTED",id);
        db.update("UPDATE handover_proofs SET decision_reason=? WHERE handover_id=?",field(reason,500),id);
        if (!approve && "SUSPENDED".equals(h.get("former_state"))) openVacancy(company,former);
    }

    private void openVacancy(UUID company,UUID member) {
        db.update("""
            INSERT INTO handovers(company_id,former_member_id,reason)
            VALUES (?,?,'Cần xác minh người phụ trách mới') ON CONFLICT DO NOTHING
            """,company,member);
    }

    public void suspend(UUID company) {
        var rows=db.queryForList("""
            UPDATE memberships SET state='SUSPENDED',ended_at=now(),rev=rev+1
            WHERE company_id=? AND state='ACTIVE' RETURNING id
            """,UUID.class,company);
        check(rows.size()==1);
    }
}
