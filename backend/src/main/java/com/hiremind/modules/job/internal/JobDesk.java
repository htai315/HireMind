package com.hiremind.modules.job.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.http.HttpStatus.*;
import static com.hiremind.modules.job.internal.JobDraft.valid;

@Service
@Profile("!worker")
class JobDesk {
    private final JdbcTemplate db;
    private final WorkIdentity identity;
    private final ObjectMapper json=new ObjectMapper();
    JobDesk(JdbcTemplate db,WorkIdentity identity) { this.db=db; this.identity=identity; }

    record Command(UUID id,Long expectedRev,String action,UUID review,UUID source,JobDraft draft,String reason,Instant end) {}
    record Scope(Actor actor,UUID company,UUID member,List<String> permissions) {
        boolean admin() {return actor.role().equals("ADMIN");}
    }

    static void allow(boolean ok) {
        if (!ok) throw new ResponseStatusException(FORBIDDEN,"Bạn chưa được phân công hoặc không có quyền thực hiện.");
    }
    static void check(boolean ok) {
        if (!ok) throw new ResponseStatusException(CONFLICT,"Tin đã thay đổi hoặc không còn đủ điều kiện. Hãy tải lại.");
    }

    private Scope scope(String secret,boolean lock) {
        Actor a=identity.actor(secret);
        String suffix=lock?" FOR SHARE":"";
        if ("ADMIN".equals(a.role())) {
            var permissions=db.queryForList("""
                SELECT permission FROM admin_permissions WHERE user_id=? AND revoked_at IS NULL
                AND permission IN ('JOB_REVIEW','JOB_EXTEND','JOB_RESTRICT')
                """+suffix,String.class,a.id());
            allow(!permissions.isEmpty());
            return new Scope(a,null,null,permissions);
        }
        allow("RECRUITER".equals(a.role()));
        var rows=db.query("SELECT company_id,member_id FROM recruiting_companies WHERE user_id=?"+suffix,
            (r,i)->new Scope(a,r.getObject(1,UUID.class),r.getObject(2,UUID.class),List.of()),a.id());
        allow(rows.size()==1);
        return rows.get(0);
    }

    private static final String LIST="""
        SELECT j.id,j.effective AS state,j.rev,j.closes_at,j.restricted,j.eligible,j.current_version_id,
            c.name AS company,r.id AS review,r.kind AS review_kind,r.proposed_end,r.job_version_id AS review_version,
            v.title,v.version_no,v.state AS last_state
        FROM job_state j JOIN companies c ON c.id=j.company_id
        LEFT JOIN job_reviews r ON r.job_id=j.id AND r.state='PENDING'
        LEFT JOIN LATERAL (SELECT id,title,version_no,state FROM job_versions
            WHERE job_id=j.id ORDER BY version_no DESC LIMIT 1) v ON true
        """;

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    Map<String,Object> desk(String secret,UUID id,String filter,int page) {
        Scope s=scope(secret,false);
        var args=new ArrayList<Object>();
        String where;
        if (s.admin()) {
            where="""
                WHERE v.id IS NOT NULL AND NOT EXISTS(SELECT FROM memberships m
                  JOIN recruiter_profiles p ON m.recruiter_id=p.id WHERE m.company_id=j.company_id AND p.user_id=?)
                """;
            args.add(s.actor.id());
        } else {
            where=" LEFT JOIN job_drafts d ON d.job_id=j.id WHERE j.owner_member_id=? AND j.eligible";
            args.add(s.member);
        }
        String sql=s.admin()?LIST:LIST.replace("v.title,v.version_no",
            "coalesce(nullif(d.body->>'title',''),v.title,'Chưa đặt tên') AS title,d.job_id IS NOT NULL AS has_draft,v.version_no");
        if (id!=null) {where+=" AND j.id=?";args.add(id);}
        else {
            valid(page>=0 && page<100000,"Trang không hợp lệ.");
            where+=switch(filter) {
                case "ALL" -> "";
                case "PENDING" -> " AND r.id IS NOT NULL";
                case "RESTRICTED" -> " AND j.restricted";
                case "PUBLISH","EXTEND" -> {args.add(filter);yield " AND r.kind=?";}
                default -> {args.add(filter);yield " AND j.effective=?";}
            };
            where+=" ORDER BY (r.id IS NOT NULL) DESC,coalesce(r.created_at,j.created_at) DESC,j.id LIMIT 21 OFFSET ?";
            args.add(page*20);
        }
        var items=db.queryForList(sql+where,args.toArray());
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("admin",s.admin());
        result.put("permissions",s.permissions());
        result.put("more",items.size()>20);
        result.put("items",items.stream().limit(20).toList());
        if (id!=null) {
            if (items.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy tin.");
            if (!s.admin()) db.queryForList("SELECT body::text FROM job_drafts WHERE job_id=?",String.class,id)
                .forEach(body->result.put("draft",json.readTree(body)));
            result.put("versions",db.queryForList("""
                SELECT * FROM jd_content WHERE job_id=? AND (version_no>
                    (SELECT coalesce(max(version_no),0)-50 FROM job_versions WHERE job_id=?)
                    OR id=(SELECT current_version_id FROM jobs WHERE id=?)) ORDER BY version_no DESC
                """,id,id,id));
            result.put("events",db.queryForList("""
                SELECT event_type,reason,created_at,version_id FROM job_events WHERE job_id=?
                ORDER BY created_at DESC,id LIMIT 50
                """,id));
        }
        return result;
    }

    @Transactional
    UUID execute(String secret,Command cmd) {
        Scope s=scope(secret,true);
        UUID actor=s.actor.id(),id=cmd.id();
        String action=cmd.action();
        valid(action!=null,"Chọn thao tác.");
        boolean writing=action.equals("save") || action.equals("submit");
        if (s.admin()) {
            String needed=switch(action) {
                case "restrict","lift" -> "JOB_RESTRICT";
                case "approve","return","reject" -> null;
                default -> throw new ResponseStatusException(FORBIDDEN,"Thao tác dành cho người phụ trách.");
            };
            if (needed!=null) allow(s.permissions.contains(needed));
        } else allow(Set.of("save","submit","discard","withdraw","pause","resume","close","extend").contains(action));
        if (id==null) {
            valid(writing && cmd.expectedRev()==null,"Thiếu mã tin.");
            UUID source=cmd.source();
            if (source!=null) allow(db.queryForObject("SELECT EXISTS(SELECT FROM jobs WHERE id=? AND owner_member_id=?)",
                Boolean.class,source,s.member));
            id=db.queryForObject("""
                INSERT INTO jobs(company_id,owner_member_id,copied_from_id,demand_key)
                VALUES (?,?,?,coalesce((SELECT demand_key FROM jobs WHERE id=?),gen_random_uuid())) RETURNING id
                """,UUID.class,s.company,s.member,source,source);
        } else {
            check(!db.queryForList("SELECT id FROM jobs WHERE id=? AND rev=? FOR UPDATE",id,cmd.expectedRev()).isEmpty());
        }
        var row=db.queryForMap("SELECT * FROM job_state WHERE id=?",id);
        if (s.admin()) {
            allow(!db.queryForObject("""
                SELECT EXISTS(SELECT FROM memberships m JOIN recruiter_profiles p ON p.id=m.recruiter_id
                  WHERE m.company_id=? AND p.user_id=?)
                """,Boolean.class,row.get("company_id"),actor));
        } else allow(s.member.equals(row.get("owner_member_id")));
        String state=(String)row.get("effective");
        boolean restricted=(boolean)row.get("restricted");
        UUID current=(UUID)row.get("current_version_id"),version=current;
        Instant end=current==null?null:((Timestamp)row.get("closes_at")).toInstant();
        var pending=db.queryForList("SELECT * FROM job_reviews WHERE job_id=? AND state='PENDING' FOR UPDATE",id);
        var review=pending.isEmpty()?null:pending.get(0);
        String reason=cmd.reason()==null?null:cmd.reason().strip();
        if (Set.of("restrict","lift","return","reject").contains(action))
            valid(reason!=null && !reason.isBlank() && reason.length()<=500,"Nhập lý do, tối đa 500 ký tự.");
        else reason=null;
        if (!Set.of("restrict","lift").contains(action)) {
            check(!restricted && !state.equals("CLOSED"));
            if (s.admin() && action.equals("approve")) {
                check(!db.queryForList("SELECT member_id FROM recruiting_companies WHERE member_id=? FOR SHARE",
                    row.get("owner_member_id")).isEmpty());
            }
        }

        switch(action) {
            case "save","submit" -> {
                check(review==null);
                JobDraft draft=cmd.draft();
                valid(draft!=null,"Thiếu dữ liệu JD.");
                if (action.equals("save")) {
                    db.update("""
                        INSERT INTO job_drafts(job_id,body) VALUES (?,?::jsonb)
                        ON CONFLICT(job_id) DO UPDATE SET body=excluded.body,updated_at=now()
                        """,id,json.writeValueAsString(draft));
                } else {
                    check(!state.equals("EXPIRED"));
                    if (current!=null) valid(db.queryForObject("SELECT position=? FROM job_versions WHERE id=?",
                        Boolean.class,draft.position()==null?"":draft.position().strip(),current),"Đổi vị trí cần tạo tin mới.");
                    else end=draft.proposed_end();
                    version=draft.submit(db,id,end);
                    request(id,version,"PUBLISH",end);
                    db.update("DELETE FROM job_drafts WHERE job_id=?",id);
                }
            }
            case "discard" -> {
                check(review==null && db.update("DELETE FROM job_drafts WHERE job_id=?",id)==1);
                if (current==null && db.queryForObject("SELECT count(*) FROM job_versions WHERE job_id=?",Integer.class,id)==0) {
                    db.update("DELETE FROM jobs WHERE id=?",id);
                    return id;
                }
            }
            case "pause","resume" -> {
                boolean pause=action.equals("pause");
                check(state.equals(pause?"OPEN":"PAUSED"));
                check(db.update("UPDATE jobs SET state=? WHERE id=? AND closes_at>clock_timestamp()",pause?"PAUSED":"OPEN",id)==1);
            }
            case "close" -> {
                check(current!=null);
                if (review!=null) resolve(review,null,"WITHDRAWN",null);
                db.update("DELETE FROM job_drafts WHERE job_id=?",id);
                db.update("UPDATE jobs SET state='CLOSED' WHERE id=?",id);
            }
            case "extend" -> {
                check(current!=null && review==null);
                valid(cmd.end()!=null && cmd.end().isAfter(end) && cmd.end().isAfter(Instant.now()),"Hạn mới phải sau hạn cũ và sau hiện tại.");
                request(id,current,"EXTEND",cmd.end());
            }
            case "restrict" -> {
                check(!restricted && current!=null);
                db.update("INSERT INTO job_restrictions(job_id,actor_id,reason) VALUES (?,?,?)",id,actor,reason);
            }
            case "lift" -> check(db.update("UPDATE job_restrictions SET lifted_at=now() WHERE job_id=? AND lifted_at IS NULL",id)==1);
            case "withdraw","approve","return","reject" -> {
                check(review!=null && review.get("id").equals(cmd.review()));
                version=(UUID)review.get("job_version_id");
                boolean extend=review.get("kind").equals("EXTEND");
                if (s.admin()) allow(s.permissions.contains(extend?"JOB_EXTEND":"JOB_REVIEW"));
                String decision=switch(action) {
                    case "approve" -> "APPROVED";
                    case "return" -> "RETURNED";
                    case "reject" -> "REJECTED";
                    default -> "WITHDRAWN";
                };
                resolve(review,s.admin()?actor:null,decision,reason);
                if (action.equals("approve")) {
                    Timestamp proposed=(Timestamp)review.get("proposed_end");
                    if (extend) {
                        check(version.equals(current));
                        check(db.update("""
                            UPDATE jobs SET closes_at=?,state=CASE WHEN state='PAUSED' THEN 'PAUSED' ELSE 'OPEN' END
                            WHERE id=? AND closes_at<? AND clock_timestamp()<?
                            """,proposed,id,proposed,proposed)==1);
                    } else {
                        check(state.equals("DRAFT") || state.equals("OPEN"));
                        publish(id,version,proposed);
                    }
                }
                if (extend) action+="_extension";
            }
            default -> throw new IllegalStateException();
        }
        db.update("UPDATE jobs SET rev=rev+1 WHERE id=?",id);
        if (!action.equals("save")) db.update("""
            INSERT INTO job_events(job_id,version_id,actor_id,event_type,reason) VALUES (?,?,?,?,?)
            """,id,version,actor,action,reason);
        return id;
    }

    private void request(UUID id,UUID version,String kind,Instant end) {
        db.update("INSERT INTO job_reviews(job_id,job_version_id,kind,proposed_end) VALUES (?,?,?,?)",
            id,version,kind,Timestamp.from(end));
    }

    private void resolve(Map<String,Object> review,UUID actor,String decision,String reason) {
        check(db.update("""
            UPDATE job_reviews SET state=?,reviewer_id=?,reason=?,decided_at=now() WHERE id=? AND state='PENDING'
            """,decision,actor,reason,review.get("id"))==1);
        if ("PUBLISH".equals(review.get("kind"))) {
            check(db.update("""
                UPDATE job_versions SET state=?,rev=rev+1,published_at=CASE WHEN ?='APPROVED' THEN now() END
                WHERE id=? AND state='PENDING_REVIEW'
                """,decision.equals("RETURNED")?"NEEDS_REVISION":decision,decision,review.get("job_version_id"))==1);
        }
    }

    private void publish(UUID id,UUID version,Timestamp proposed) {
        check(db.update("""
            UPDATE jobs SET state='OPEN',current_version_id=?,closes_at=coalesce(closes_at,?),
                headcount=(SELECT headcount FROM job_versions WHERE id=?)
            WHERE id=? AND state IN ('DRAFT','OPEN') AND coalesce(closes_at,?)>clock_timestamp()
            """,version,proposed,version,id,proposed)==1);
        check(db.update("""
            INSERT INTO job_search_documents(job_id,job_version_id,keywords,public_text)
            SELECT id,version_id,unaccent(lower(concat_ws(' ',title,position,company,level,mandatory,preferred))),
                   unaccent(lower(concat_ws(' ',description,experience,office,allowed,benefits)))
            FROM public_jobs WHERE id=? AND version_id=?
            ON CONFLICT(job_id) DO UPDATE SET job_version_id=excluded.job_version_id,keywords=excluded.keywords,
                public_text=excluded.public_text,rev=job_search_documents.rev+1
            """,id,version)==1);
    }
}
