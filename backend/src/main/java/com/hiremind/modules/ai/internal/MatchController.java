package com.hiremind.modules.ai.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/matches")
class MatchController {
    private final JdbcTemplate db;
    private final WorkIdentity identity;
    private final MatchReport report;
    MatchController(JdbcTemplate db,WorkIdentity identity,MatchReport report) {
        this.db=db; this.identity=identity; this.report=report;
    }

    record Start(UUID resumeVersion,UUID jobVersion,UUID application,String policyVersion) {}
    private static void visible(boolean condition) {
        if(!condition) throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy kết quả trong phạm vi hiện tại.");
    }
    private static String purpose(Actor actor) {
        return switch(actor.role()) {
            case "CANDIDATE" -> "CV_JD_MATCHING";
            case "RECRUITER" -> "RECRUITER_ANALYSIS";
            default -> throw new ResponseStatusException(FORBIDDEN,"Vai trò không phù hợp.");
        };
    }

    @GetMapping
    List<Map<String,Object>> list(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
                                  @RequestParam(required=false) UUID application) {
        Actor a=identity.actor(secret);
        if(application!=null) {
            visible(a.role().equals("RECRUITER"));
            return db.queryForList("""
                SELECT id FROM active_matches WHERE application_id=? AND actor_id=? AND purpose=? AND model_key=?
                """,application,a.id(),purpose(a),MatchWorker.MODEL);
        }
        visible(a.role().equals("CANDIDATE"));
        // A private grant must remain revocable even after the job stops accepting resumes.
        return db.queryForList("""
            SELECT t.id,t.grant_id,t.resume_version_id,t.job_version_id,j.title,j.version_no AS jd_version,
                v.original_name,v.version_no AS cv_version FROM ai_tasks t
            JOIN consent_grants g ON g.id=t.grant_id AND g.revoked_at IS NULL
            JOIN candidates c ON c.id=g.candidate_id AND c.user_id=t.actor_id
            JOIN resume_versions v ON v.id=t.resume_version_id JOIN job_versions j ON j.id=t.job_version_id
            WHERE t.actor_id=? AND t.purpose=? AND t.kind='MATCH' ORDER BY t.created_at DESC
            """,a.id(),purpose(a));
    }

    @PostMapping
    @Transactional
    Map<String,UUID> start(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
            @RequestHeader("Idempotency-Key") UUID key,@RequestBody Start input) {
        Actor a=identity.actor(secret);
        String purpose=purpose(a);
        boolean personal=purpose.equals("CV_JD_MATCHING");
        visible(input.resumeVersion()!=null && input.jobVersion()!=null);
        UUID grant;
        UUID parse=null;
        if(personal) {
            if(input.application()!=null || !"matching-1".equals(input.policyVersion()))
                throw new ResponseStatusException(BAD_REQUEST,"Hãy xác nhận quyền đối chiếu cho cặp CV và JD này.");
            var candidates=db.queryForList("""
                SELECT c.id FROM candidates c JOIN resume_versions v ON v.candidate_id=c.id
                JOIN resumes r ON r.id=v.resume_id AND r.archived_at IS NULL
                JOIN files f ON f.id=v.file_id AND f.state='READY' AND f.deleted_at IS NULL AND f.owner_id=c.user_id
                WHERE c.user_id=? AND v.id=? AND EXISTS(SELECT FROM public_jobs WHERE version_id=?)
                FOR UPDATE OF c
                """,UUID.class,a.id(),input.resumeVersion(),input.jobVersion());
            visible(!candidates.isEmpty());
            UUID candidate=candidates.get(0);
            var parses=db.queryForList("""
                SELECT p.id FROM active_cv_parses p JOIN consent_grants g ON g.id=p.grant_id
                WHERE p.resume_version_id=? AND p.actor_id=? AND p.state='SUCCEEDED' FOR SHARE OF g
                """,UUID.class,input.resumeVersion(),a.id());
            if(parses.size()!=1) throw new ResponseStatusException(CONFLICT,"Hãy cho phép đọc CV và chờ đọc xong trước khi đối chiếu.");
            parse=parses.get(0);
            String scope=input.resumeVersion()+":"+input.jobVersion();
            var granted=db.queryForList("""
                SELECT id FROM consent_grants WHERE candidate_id=? AND purpose=? AND scope_key=? AND revoked_at IS NULL FOR UPDATE
                """,UUID.class,candidate,purpose,scope);
            if(granted.isEmpty()) {
                grant=db.queryForObject("""
                    INSERT INTO consent_grants(candidate_id,purpose,scope_key,resume_version_id,job_version_id,policy_version)
                    VALUES (?,?,?,?,?,'matching-1') RETURNING id
                    """,UUID.class,candidate,purpose,scope,input.resumeVersion(),input.jobVersion());
                event(grant,"GRANT");
            } else grant=granted.get(0);
        } else {
            visible(input.application()!=null);
            var current=db.queryForList("""
                SELECT g.id FROM readable_submissions s JOIN consent_grants g ON g.id=s.grant_id
                WHERE s.id=? AND s.recruiter=? AND s.resume_version_id=? AND g.revoked_at IS NULL
                    AND effective_jd(s.id)=? AND g.job_version_id=effective_jd(s.id) FOR UPDATE OF g
                """,UUID.class,input.application(),a.id(),input.resumeVersion(),input.jobVersion());
            visible(current.size()==1);
            grant=current.get(0);
        }
        String request="match:"+key;
        var used=db.queryForList("""
            SELECT t.grant_id FROM match_receipts r JOIN ai_tasks t ON t.id=r.task_id
            WHERE r.actor_id=? AND r.request_key=?
            """,UUID.class,a.id(),key);
        if(!used.isEmpty() && !grant.equals(used.get(0)))
            throw new ResponseStatusException(CONFLICT,"Lần xác nhận này đã hết hiệu lực.");
        var prior=db.queryForList("""
            SELECT id FROM ai_tasks WHERE actor_id=? AND grant_id=? AND kind='MATCH' AND state NOT IN ('CANCELLED','STALE')
            """,UUID.class,a.id(),grant);
        UUID task;
        if(prior.isEmpty()) {
            task=db.queryForObject("""
                INSERT INTO ai_tasks(actor_id,grant_id,purpose,kind,application_id,resume_version_id,job_version_id,request_key,model_config)
                VALUES (?,?,?,'MATCH',?,?,?,?,jsonb_build_object('model_key',?::text)) RETURNING id
                """,UUID.class,a.id(),grant,purpose,input.application(),input.resumeVersion(),input.jobVersion(),request,MatchWorker.MODEL);
            db.update("""
                INSERT INTO match_runs(task_id,grant_rev,model_key,parse_task_id)
                SELECT ?,rev,?,? FROM consent_grants WHERE id=?
                """,task,MatchWorker.MODEL,parse,grant);
        } else {
            task=prior.get(0);
            if(used.isEmpty() && db.update("""
                UPDATE ai_tasks SET state='QUEUED',rev=rev+1,error_code=NULL,finished_at=NULL
                WHERE id=? AND state='FAILED'
                """,task)==1)
                db.update("UPDATE match_runs SET attempts=0,lease_until=NULL WHERE task_id=?",task);
        }
        if(used.isEmpty()) db.update("INSERT INTO match_receipts(actor_id,request_key,task_id) VALUES (?,?,?)",a.id(),key,task);
        visible(identity.actor(secret).equals(a) && allowed(a,task));
        return Map.of("id",task);
    }

    private boolean allowed(Actor a,UUID id) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT FROM active_matches WHERE id=? AND actor_id=? AND purpose=? AND model_key=?)
            """,Boolean.class,id,a.id(),purpose(a),MatchWorker.MODEL));
    }

    @GetMapping("/{id}")
    Map<String,Object> read(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id) {
        Actor a=identity.actor(secret);
        var rows=db.queryForList("""
            SELECT m.id,m.state,m.resume_version_id,m.job_version_id,m.vector_ready,
                j.experience,j.version_no AS jd_version,v.version_no AS cv_version
            FROM active_matches m JOIN job_versions j ON j.id=m.job_version_id
            JOIN resume_versions v ON v.id=m.resume_version_id
            WHERE m.id=? AND m.actor_id=? AND m.purpose=? AND m.model_key=?
            """,id,a.id(),purpose(a),MatchWorker.MODEL);
        visible(!rows.isEmpty());
        var data=rows.get(0);
        if("SUCCEEDED".equals(data.get("state"))) {
            boolean intact=Boolean.TRUE.equals(db.queryForObject("""
                SELECT coalesce((SELECT (t.model_config->>'passages')::int=count(p.chunk_no)
                   AND t.model_config->>'model_key'=m.model_key
                   AND count(p.chunk_no) FILTER(WHERE p.model_key IS DISTINCT FROM
                       (CASE WHEN m.vector_ready THEN m.model_key ELSE NULL END))=0
                FROM active_matches m JOIN ai_tasks t ON t.id=m.id
                LEFT JOIN match_passages p ON p.task_id=t.id
                WHERE m.id=? GROUP BY t.id,m.model_key,m.vector_ready),false)
                """,Boolean.class,id));
            if(!intact) throw new ResponseStatusException(CONFLICT,"Nguồn đã thay đổi. Hãy kiểm tra thủ công trên CV gốc.");
            var issues=db.queryForList("SELECT jsonb_array_elements_text(issues) FROM match_runs WHERE task_id=?",String.class,id);
            data.put("issues",issues);
            data.put("criteria",report.criteria(id,!issues.isEmpty()));
        }
        visible(identity.actor(secret).equals(a) && allowed(a,id));
        return data;
    }

    private void event(UUID id,String action) {
        db.update("""
            INSERT INTO consent_events(candidate_id,grant_id,purpose,action,scope_key,policy_version)
            SELECT candidate_id,id,purpose,?,scope_key,policy_version FROM consent_grants WHERE id=?
            """,action,id);
    }

    @PostMapping("/{id}/revoke")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void revoke(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id) {
        Actor a=identity.actor(secret);
        visible(a.role().equals("CANDIDATE"));
        var grants=db.queryForList("""
            UPDATE consent_grants g SET revoked_at=clock_timestamp(),rev=g.rev+1
            FROM ai_tasks t,candidates c WHERE t.id=? AND t.actor_id=? AND t.grant_id=g.id
            AND g.purpose='CV_JD_MATCHING' AND g.revoked_at IS NULL AND c.id=g.candidate_id AND c.user_id=t.actor_id
            RETURNING g.id
            """,UUID.class,id,a.id());
        visible(!grants.isEmpty());
        event(grants.get(0),"REVOKE");
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",ex.getReason()));
    }
}
