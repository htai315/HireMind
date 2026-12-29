package com.hiremind.modules.resume.internal;

import com.hiremind.modules.candidate.api.CandidateAccess;
import com.hiremind.modules.storage.api.ResumeFiles;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static com.hiremind.modules.candidate.api.CandidateAccess.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/candidate/resumes")
class LibraryController {
    private final JdbcTemplate db;
    private final CandidateAccess access;
    private final ResumeFiles files;
    private final TransactionTemplate tx;

    LibraryController(JdbcTemplate db,CandidateAccess access,ResumeFiles files,TransactionTemplate tx) {
        this.db=db; this.access=access; this.files=files; this.tx=tx;
    }

    @GetMapping
    List<Map<String,Object>> list(@CookieValue(value="HM_SESSION",defaultValue="") String secret) {
        return db.queryForList("""
            SELECT r.id,r.name,r.rev,r.slot,v.id AS version,v.version_no,v.original_name,f.byte_size,
                   f.media_type,v.created_at,coalesce(d.resume_version_id=v.id,false) AS selected,
                   f.state='READY' AND f.deleted_at IS NULL AS ready,coalesce(p.state,'NOT_STARTED') AS parsing
            FROM resumes r JOIN resume_versions v ON v.resume_id=r.id JOIN files f ON f.id=v.file_id
            LEFT JOIN resume_defaults d ON d.candidate_id=r.candidate_id
            LEFT JOIN active_cv_parses p ON p.resume_version_id=v.id
            WHERE r.candidate_id=? AND r.archived_at IS NULL
            ORDER BY r.slot,v.version_no DESC
            """,access.find(access.user(secret)));
    }

    private void current(UUID id,UUID candidate,Long rev) {
        require(!db.queryForList("""
            SELECT id FROM resumes WHERE id=? AND candidate_id=? AND rev=? AND archived_at IS NULL FOR UPDATE
            """,id,candidate,rev).isEmpty());
    }

    @PostMapping
    Map<String,UUID> upload(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
            @RequestParam MultipartFile file,@RequestParam(required=false) String name,
            @RequestParam(required=false) UUID resume,@RequestParam(required=false) Long rev,
            @RequestParam(defaultValue="false") boolean parse) {
        UUID user=access.user(secret);
        String label=resume==null?field(name,120):null;
        var upload=files.validate(file);
        return tx.execute(status->{
            // Stage the private object before locking the candidate. Rollback removes only this new key.
            UUID fileId=files.attach(user,upload);
            require(user.equals(access.user(secret)));
            UUID candidate=access.lock(user), id=resume;
            if (id==null) {
                Integer slot=db.queryForObject("""
                    SELECT min(n) FROM generate_series(1,10) n WHERE NOT EXISTS
                    (SELECT FROM resumes WHERE candidate_id=? AND slot=n)
                    """,Integer.class,candidate);
                if (slot==null) throw new ResponseStatusException(CONFLICT,"Thư viện đã có 10 CV. Hãy gỡ một CV hoặc thêm phiên bản.");
                id=db.queryForObject("INSERT INTO resumes(candidate_id,name,slot) VALUES (?,?,?) RETURNING id",
                    UUID.class,candidate,label,slot);
            } else {
                current(id,candidate,rev);
                db.update("UPDATE resumes SET rev=rev+1 WHERE id=?",id);
            }
            UUID version=db.queryForObject("""
                INSERT INTO resume_versions(resume_id,candidate_id,version_no,file_id,original_name)
                SELECT ?,?,coalesce(max(version_no),0)+1,?,? FROM resume_versions WHERE resume_id=? RETURNING id
                """,UUID.class,id,candidate,fileId,upload.name(),id);
            if (parse) grant(user,candidate,version);
            return Map.of("id",id,"version",version);
        });
    }

    record Change(UUID id,Long rev,String action,String name,UUID version) {}

    @PostMapping("/change")
    @Transactional
    void change(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@RequestBody Change input) {
        UUID user=access.user(secret), candidate=access.lock(user);
        UUID id=input.id(), version=input.version();
        current(id,candidate,input.rev());
        String action=field(input.action(),20);
        if (action.equals("rename")) {
            db.update("UPDATE resumes SET name=?,rev=rev+1 WHERE id=?",field(input.name(),120),id);
            return;
        }
        if (action.equals("archive")) {
            for (var v:db.queryForList("SELECT id FROM resume_versions WHERE resume_id=?",UUID.class,id))
                revoke(candidate,v);
            db.update("UPDATE resumes SET archived_at=now(),slot=NULL,rev=rev+1 WHERE id=?",id);
            return;
        }
        var rows=db.queryForList("""
            SELECT f.state,f.deleted_at FROM resume_versions v JOIN files f ON v.file_id=f.id
            WHERE v.id=? AND v.resume_id=? AND f.owner_id=? FOR SHARE OF f
            """,version,id,user);
        if (rows.isEmpty()) throw missing();
        if (action.equals("revoke")) revoke(candidate,version);
        else if (action.equals("unset")) {
            require(db.update("DELETE FROM resume_defaults WHERE candidate_id=? AND resume_version_id=?",candidate,version)==1);
        } else {
            require("READY".equals(rows.get(0).get("state")) && rows.get(0).get("deleted_at")==null);
            switch (action) {
                case "default" -> db.update("""
                    INSERT INTO resume_defaults(candidate_id,resume_version_id) VALUES (?,?)
                    ON CONFLICT(candidate_id) DO UPDATE SET resume_version_id=excluded.resume_version_id,
                    rev=resume_defaults.rev+1
                    """,candidate,version);
                case "parse" -> grant(user,candidate,version);
                case "retry" -> {
                    UUID task=db.queryForList("""
                        UPDATE ai_tasks SET state='QUEUED',finished_at=NULL,error_code=NULL,rev=rev+1
                        WHERE id IN (SELECT id FROM active_cv_parses WHERE resume_version_id=? AND state='FAILED')
                        RETURNING id
                        """,UUID.class,version).stream().findFirst().orElseThrow(CandidateAccess::missing);
                    db.update("UPDATE resume_parse_runs SET attempts=0,lease_until=NULL WHERE task_id=?",task);
                }
                default -> throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Lựa chọn không hợp lệ.");
            }
        }
        db.update("UPDATE resumes SET rev=rev+1 WHERE id=?",id);
    }

    private void grant(UUID user,UUID candidate,UUID version) {
        UUID grant=db.queryForObject("""
            INSERT INTO consent_grants(candidate_id,purpose,scope_key,resume_version_id,policy_version)
            VALUES (?,'CV_PARSING',?,?,'cv-1') RETURNING id
            """,UUID.class,candidate,version.toString(),version);
        event(grant,"GRANT");
        UUID task=db.queryForObject("""
            INSERT INTO ai_tasks(actor_id,grant_id,purpose,kind,resume_version_id,request_key,model_config)
            VALUES (?,?,'CV_PARSING','PARSE',?,?,'{"parser":"text-v1","byteBudget":96}') RETURNING id
            """,UUID.class,user,grant,version,"cv:"+grant);
        db.update("INSERT INTO resume_parse_runs(task_id,grant_rev) VALUES (?,1)",task);
    }

    private void revoke(UUID candidate,UUID version) {
        var grants=db.queryForList("""
            UPDATE consent_grants SET revoked_at=clock_timestamp(),rev=rev+1
            WHERE candidate_id=? AND resume_version_id=? AND purpose='CV_PARSING' AND revoked_at IS NULL
            RETURNING id
            """,UUID.class,candidate,version);
        for (var grant:grants) {
            event(grant,"REVOKE");
            db.update("UPDATE ai_tasks SET state='CANCELLED',rev=rev+1,finished_at=now() WHERE grant_id=?",grant);
            db.update("DELETE FROM source_chunks WHERE task_id IN (SELECT id FROM ai_tasks WHERE grant_id=?)",grant);
            db.update("""
                UPDATE resume_parse_runs SET issues='[]',lease_until=NULL
                WHERE task_id IN (SELECT id FROM ai_tasks WHERE grant_id=?)
                """,grant);
        }
    }

    private void event(UUID grant,String action) {
        db.update("""
            INSERT INTO consent_events(candidate_id,grant_id,purpose,action,scope_key,policy_version)
            SELECT candidate_id,id,purpose,?,scope_key,policy_version FROM consent_grants WHERE id=?
            """,action,grant);
    }

    @GetMapping("/{version}/analysis")
    @Transactional
    Map<String,Object> analysis(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID version) {
        UUID user=access.user(secret);
        var ids=db.queryForList("""
            SELECT id FROM active_cv_parses WHERE resume_version_id=? AND actor_id=? AND state='SUCCEEDED' FOR SHARE
            """,UUID.class,version,user);
        if (ids.isEmpty()) throw missing();
        var chunks=db.queryForList("""
            SELECT id,section_key,page_no,chunk_no,body FROM source_chunks WHERE task_id=? ORDER BY chunk_no
            """,ids.get(0));
        var issues=db.queryForList("SELECT jsonb_array_elements_text(issues) FROM resume_parse_runs WHERE task_id=?",
            String.class,ids.get(0));
        var matches=new LinkedHashMap<String,Object>();
        for (var skill:db.queryForList("""
                SELECT name,normalized_name AS term FROM skills WHERE state='APPROVED'
                UNION SELECT s.name,a.alias_norm FROM skills s JOIN skill_aliases a ON a.skill_id=s.id
                WHERE s.state='APPROVED' AND a.retired_at IS NULL ORDER BY name
                """)) {
            String name=(String)skill.get("name");
            var pattern=Pattern.compile("(?iu)(?<![\\p{L}\\d+#])"+Pattern.quote((String)skill.get("term"))+"(?![\\p{L}\\d+#])");
            for (var chunk:chunks) if (pattern.matcher((String)chunk.get("body")).find()) {
                matches.putIfAbsent(name,chunk.get("id"));
                break;
            }
        }
        return Map.of("chunks",chunks,"issues",issues,"skills",matches);
    }

    @GetMapping("/{version}/file")
    ResponseEntity<byte[]> download(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
                                   @PathVariable UUID version,@RequestParam(defaultValue="false") boolean preview) {
        UUID user=access.user(secret);
        var rows=db.queryForList("""
            SELECT v.file_id,v.original_name,f.media_type FROM resume_versions v JOIN resumes r ON v.resume_id=r.id
            JOIN candidates c ON c.id=r.candidate_id JOIN files f ON v.file_id=f.id
            WHERE v.id=? AND c.user_id=? AND r.archived_at IS NULL AND f.state='READY'
            AND f.purpose='RESUME' AND f.owner_id=? AND f.deleted_at IS NULL
            """,version,user,user);
        String action=preview?"PREVIEW":"STREAM";
        if (rows.isEmpty()) {
            db.update("""
                INSERT INTO file_access_log(file_id,actor_id,action,decision,reason_code)
                SELECT file_id,?,?,'DENY','NOT_AVAILABLE' FROM resume_versions WHERE id=?
                """,user,action,version);
            throw missing();
        }
        var row=rows.get(0);
        UUID fileId=(UUID)row.get("file_id");
        byte[] bytes=files.read(user,fileId);
        String media=(String)row.get("media_type");
        if (preview && !"application/pdf".equals(media)) {
            bytes=files.previewDocx(bytes).getBytes(StandardCharsets.UTF_8);
            media="text/plain;charset=UTF-8";
        }
        require(access.user(secret).equals(user));
        require(db.update("""
            INSERT INTO file_access_log(file_id,actor_id,action,decision,reason_code)
            SELECT f.id,?,?,'ALLOW','OWNER' FROM files f JOIN resume_versions v ON f.id=v.file_id
            JOIN resumes r ON v.resume_id=r.id WHERE f.id=? AND f.owner_id=? AND r.archived_at IS NULL
            AND f.state='READY' AND f.deleted_at IS NULL
            """,user,action,fileId,user)==1);
        var disposition=(preview?ContentDisposition.inline():ContentDisposition.attachment())
            .filename((String)row.get("original_name"),StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header("Content-Disposition",disposition.toString())
            .header("X-Content-Type-Options","nosniff").contentType(MediaType.parseMediaType(media)).body(bytes);
    }
}
