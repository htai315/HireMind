package com.hiremind.modules.job.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.candidate.api.CandidateAccess;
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
@RequestMapping("/api/v1/jobs/discovery")
class DiscoveryController {
    private final JdbcTemplate db;
    private final WorkIdentity auth;
    private final CandidateAccess access;
    DiscoveryController(JdbcTemplate db,WorkIdentity auth,CandidateAccess access){
        this.db=db;this.auth=auth;this.access=access;
    }
    record Choice(String action,UUID id,String reason,Boolean remove,UUID grant,Long revision,Boolean enabled){}
    record Preference(String kind,String value){}
    record Personal(UUID candidate,UUID grant,String terms,List<Preference> required){}
    private static final Set<String> REASONS=Set.of("SALARY","LOCATION","SKILLS","LEVEL","COMPANY","APPLIED","OTHER");
    private static void check(boolean ok,String message){
        if(!ok)throw new ResponseStatusException(CONFLICT,message);
    }
    private boolean admin(UUID user){
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT FROM admin_permissions WHERE user_id=? AND permission='SEARCH_RANKING' AND revoked_at IS NULL)
            """,Boolean.class,user));
    }

    UUID viewer(String secret){
        if(secret.isEmpty())return null;
        try {
            var actor=auth.actor(secret);
            return actor.role().equals("CANDIDATE")?access.find(actor.id()):null;
        } catch(ResponseStatusException ex){
            if(ex.getStatusCode().value()==401)return null;
            throw ex;
        }
    }

    @GetMapping
    Map<String,Object> settings(@CookieValue(value="HM_SESSION",defaultValue="") String secret){
        if(secret.isEmpty())return Map.of();
        var a=auth.actor(secret);
        if(a.role().equals("ADMIN") && admin(a.id()))
            return db.queryForMap("SELECT 'ADMIN' AS role,rerank,rev FROM ranking_settings");
        if(!a.role().equals("CANDIDATE"))return Map.of();
        UUID c=access.find(a.id());
        var result=new HashMap<String,Object>();
        result.put("role","CANDIDATE");
        result.put("grant",db.queryForList("""
            SELECT id FROM consent_grants WHERE candidate_id=? AND purpose='JOB_RECOMMENDATION' AND revoked_at IS NULL
            """,UUID.class,c).stream().findFirst().orElse(null));
        result.put("choices",db.queryForList("""
            SELECT x.kind,coalesce(x.job_id,x.company_id) AS id,x.reason,coalesce(j.title,c.name) AS title,
                EXISTS(SELECT FROM discovery_choices h WHERE h.candidate_id=x.candidate_id AND
                    ((h.kind='HIDE_JOB' AND h.job_id=x.job_id) OR
                     (h.kind='HIDE_COMPANY' AND h.company_id=j.company_id))) AS hidden
            FROM discovery_choices x LEFT JOIN public_jobs j ON j.id=x.job_id
            LEFT JOIN companies c ON c.id=x.company_id WHERE x.candidate_id=? ORDER BY x.created_at DESC
            """,c));
        return result;
    }

    Personal profile(UUID c){
        if(c==null)throw new ResponseStatusException(FORBIDDEN,"Hãy đăng nhập và cho phép gợi ý cá nhân.");
        var grants=db.queryForList("""
            SELECT g.id FROM consent_grants g JOIN candidates c ON c.id=g.candidate_id
            WHERE g.candidate_id=? AND g.purpose='JOB_RECOMMENDATION' AND g.revoked_at IS NULL
              AND c.readiness<>'TEMPORARILY_PAUSED'
            """,UUID.class,c);
        check(!grants.isEmpty(),"Hãy cấp quyền gợi ý và kiểm tra trạng thái tạm dừng tìm việc.");
        var goals=db.queryForList("SELECT target_position,mode FROM career_goals WHERE candidate_id=? ORDER BY created_at DESC,id",c);
        List<String> terms=new ArrayList<>();
        for(var goal:goals) if(!"CURRENT".equals(goal.get("mode"))) terms.add((String)goal.get("target_position"));
        if(goals.isEmpty() || goals.stream().anyMatch(g->!"TARGET".equals(g.get("mode")))){
            terms.addAll(db.queryForList("SELECT title FROM experiences WHERE candidate_id=? ORDER BY ongoing DESC,started_on DESC NULLS LAST LIMIT 2",String.class,c));
            terms.addAll(db.queryForList("""
                SELECT s.name FROM candidate_skills x JOIN skills s ON s.id=x.skill_id WHERE x.candidate_id=?
                  AND NOT x.learning AND s.state='APPROVED' ORDER BY s.name LIMIT 8
                """,String.class,c));
        }
        var required=new ArrayList<Preference>();
        for(var pref:db.queryForList("SELECT kind,importance,criteria->>'value' AS val FROM preferences WHERE candidate_id=? ORDER BY id",c)){
            String kind=(String)pref.get("kind"),value=(String)pref.get("val");
            if("REQUIRED".equals(pref.get("importance"))) required.add(new Preference(kind,value));
            if(kind.equals("SKILL")) terms.add(value);
        }
        check(!terms.isEmpty(),"Thêm vị trí mục tiêu hoặc kỹ năng trong Hồ sơ và CV để nhận gợi ý.");
        return new Personal(c,grants.get(0),String.join(" ",terms),required);
    }

    @PostMapping
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void change(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@RequestBody Choice input){
        if("RERANK".equals(input.action())){
            var actor=auth.actor(secret);
            if(!actor.role().equals("ADMIN") || !admin(actor.id()))throw new ResponseStatusException(FORBIDDEN,"Thiếu quyền quản lý tìm kiếm.");
            check(input.enabled()!=null && input.revision()!=null,"Cần trạng thái và phiên bản cấu hình.");
            var ids=db.queryForList("UPDATE ranking_settings SET rerank=?,rev=rev+1 WHERE rev=? RETURNING id",
                UUID.class,Boolean.TRUE.equals(input.enabled()),input.revision());
            check(!ids.isEmpty(),"Cấu hình đã thay đổi. Hãy tải lại.");
            db.update("""
                INSERT INTO audit_entries(actor_id,action,resource_type,resource_id,outcome,request_id)
                VALUES (?,?,'ranking_settings',?,'SUCCESS',gen_random_uuid())
                """,actor.id(),Boolean.TRUE.equals(input.enabled())?"RERANK_ON":"RERANK_OFF",ids.get(0));
            return;
        }
        UUID c=access.lock(access.user(secret));
        String action=input.action();
        if("GRANT".equals(action)||"REVOKE".equals(action)){
            UUID grant;
            if(action.equals("GRANT")){
                var rows=db.queryForList("""
                    INSERT INTO consent_grants(candidate_id,purpose,scope_key,policy_version)
                    VALUES (?,'JOB_RECOMMENDATION',?,'recommendation-1') ON CONFLICT DO NOTHING RETURNING id
                    """,UUID.class,c,c.toString());
                if(rows.isEmpty())return;
                grant=rows.get(0);
            }else{
                grant=input.grant();
                check(db.update("""
                    UPDATE consent_grants SET revoked_at=clock_timestamp(),rev=rev+1 WHERE id=? AND candidate_id=?
                        AND purpose='JOB_RECOMMENDATION' AND revoked_at IS NULL
                    """,grant,c)==1,"Quyền gợi ý đã thay đổi.");
            }
            db.update("""
                INSERT INTO consent_events(candidate_id,grant_id,purpose,action,scope_key,policy_version)
                SELECT candidate_id,id,purpose,?,scope_key,policy_version FROM consent_grants WHERE id=?
                """,action,grant);
            return;
        }
        check(action!=null && Set.of("SAVE","HIDE_JOB","HIDE_COMPANY","FEEDBACK").contains(action) && input.id()!=null,
            "Lựa chọn không hợp lệ.");
        boolean company=action.equals("HIDE_COMPANY");
        if(Boolean.TRUE.equals(input.remove())){
            db.update("DELETE FROM discovery_choices WHERE candidate_id=? AND kind=? AND coalesce(job_id,company_id)=?",
                c,action,input.id());
            return;
        }
        check(!db.queryForList("SELECT id FROM public_jobs WHERE "+(company?"company_id":"id")+"=? LIMIT 1",input.id()).isEmpty(),
            "Tin không còn nhận hồ sơ.");
        String reason=action.equals("SAVE")?null:input.reason();
        check(action.equals("SAVE") || reason!=null && (REASONS.contains(reason) ||
            action.equals("FEEDBACK") && Set.of("USEFUL","IRRELEVANT").contains(reason)),"Hãy chọn lý do.");
        db.update("""
            INSERT INTO discovery_choices(candidate_id,kind,job_id,company_id,reason) VALUES (?,?,?,?,?)
            ON CONFLICT(candidate_id,kind,job_id,company_id) DO UPDATE SET reason=excluded.reason,created_at=now()
            """,c,action,company?null:input.id(),company?input.id():null,reason);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException ex){
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",ex.getReason()));
    }
}
