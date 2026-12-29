package com.hiremind.modules.application.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.interview.api.InterviewBook;
import com.hiremind.modules.offer.api.OfferBook;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import com.hiremind.modules.storage.api.ResumeFiles;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/applications")
class ApplicationController {
    private final WorkIdentity identity;
    private final SubmissionService service;
    private final ResumeFiles files;
    private final JdbcTemplate db;

    private final InterviewBook interviews;
    private final OfferBook offers;
    ApplicationController(WorkIdentity identity,SubmissionService service,ResumeFiles files,JdbcTemplate db,InterviewBook interviews,OfferBook offers) {
        this.offers=offers;
        this.interviews=interviews;
        this.identity=identity; this.service=service; this.files=files; this.db=db;
    }

    @PostMapping
    @ResponseStatus(CREATED)
    SubmissionService.Receipt submit(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
            @RequestHeader("Idempotency-Key") UUID key,@RequestBody SubmissionService.Submit input) {
        return service.submit(secret,key,input);
    }

    @PostMapping("/{id}/consent")
    @ResponseStatus(NO_CONTENT)
    void consent(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                 @RequestBody SubmissionService.Consent input) {
        service.changeConsent(secret,id,input);
    }

    private String scope(Actor actor) {
        return switch(actor.role()) {
            case "CANDIDATE" -> "applicant=?";
            case "RECRUITER" -> "recruiter=?";
            default -> throw new ResponseStatusException(FORBIDDEN,"Hãy chọn vai trò phù hợp.");
        };
    }

    @GetMapping
    Map<String,Object> list(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
            @RequestParam(required=false) UUID job,@RequestParam(required=false) UUID resume,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="") String state,
            @RequestParam(defaultValue="") String code,@RequestParam(required=false) java.time.LocalDate day) {
        Actor actor=identity.actor(secret);
        if (page<0 || page>100000) throw new ResponseStatusException(BAD_REQUEST,"Trang không hợp lệ.");
        var args=new ArrayList<Object>();
        args.add(actor.id());
        String where=scope(actor);
        if (job!=null) {where+=" AND job_id=?";args.add(job);}
        if (resume!=null) {where+=" AND resume_version_id=?";args.add(resume);}
        if (!state.isBlank()) {where+=" AND state=?";args.add(state);}
        if (!code.isBlank()) {where+=" AND strpos(id::text,lower(?))>0";args.add(code.strip());}
        if (day!=null) {where+=" AND (created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date=?";args.add(day);}
        args.add(page*20);
        var rows=db.queryForList("""
            SELECT id,title,company,job_id,jd_number,cv_number,created_at,state,rev FROM readable_submissions WHERE
            """+where+" ORDER BY created_at DESC,id LIMIT 21 OFFSET ?",args.toArray());
        return Map.of("role",actor.role(),"items",rows.stream().limit(20).toList(),"more",rows.size()>20);
    }

    @GetMapping("/calendar/reminders")
    InterviewBook.Reminders reminders(@CookieValue(value="HM_SESSION",defaultValue="") String secret) {
        var actor=identity.actor(secret);
        scope(actor);
        return interviews.preferences(actor.id());
    }

    @PostMapping("/calendar/reminders")
    @ResponseStatus(NO_CONTENT)
    void reminders(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@RequestBody InterviewBook.Reminders settings) {
        var actor=identity.actor(secret);
        scope(actor);
        interviews.preferences(actor.id(),settings);
    }

    @GetMapping("/calendar")
    List<Map<String,Object>> calendar(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
            @RequestParam java.time.Instant from,@RequestParam java.time.Instant to) {
        var actor=identity.actor(secret);
        scope(actor);
        if(!to.isAfter(from) || java.time.Duration.between(from,to).toDays()>32 || from.isBefore(java.time.Instant.EPOCH)
                || to.isAfter(java.time.Instant.parse("9999-12-31T00:00:00Z")))
            throw new ResponseStatusException(BAD_REQUEST,"Khoảng thời gian không hợp lệ.");
        return interviews.calendar(actor.id(),actor.role().equals("CANDIDATE"),from,to);
    }

    @GetMapping("/closed")
    Map<String,Object> closed(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
            @RequestParam(required=false) UUID job,@RequestParam(defaultValue="0") int page) {
        Actor actor=identity.actor(secret);
        if(!actor.role().equals("RECRUITER")) throw missing();
        if(page<0 || page>100000) throw new ResponseStatusException(BAD_REQUEST,"Trang không hợp lệ.");
        var rows=db.queryForList("""
            SELECT id,title,company,job_id,created_at,closed_at,state FROM closed_application_log
            WHERE recruiter=? AND (?::uuid IS NULL OR job_id=?) ORDER BY closed_at DESC,id LIMIT 21 OFFSET ?
            """,actor.id(),job,job,page*20);
        return Map.of("role",actor.role(),"items",rows.stream().limit(20).toList(),"more",rows.size()>20);
    }

    @GetMapping("/{id}")
    Map<String,Object> detail(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id) {
        Actor actor=identity.actor(secret);
        var rows=db.queryForList("""
            SELECT id,title,company,job_id,jd_number,cv_number,created_at,state,email,phone,cover_letter,original_name,
                submitted_version_id,resume_version_id,confirmed_at,grant_id,grant_id IS NOT NULL AS allowed,
                recruiter IS NOT NULL AS can_grant,rev,effective_jd(id) AS effective_version_id,
                EXISTS(SELECT FROM public_jobs p WHERE p.id=s.job_id) AS accepting
            FROM readable_submissions s WHERE id=? AND
            """+scope(actor),id,actor.id());
        if (rows.isEmpty()) throw missing();
        var item=rows.get(0);
        if (actor.role().equals("CANDIDATE")) {
            item.putAll(db.queryForMap("""
                SELECT a.previous_id,b.id AS next_id FROM applications a
                LEFT JOIN applications b ON b.previous_id=a.id WHERE a.id=?
                """,id));
        } else {
            item.remove("grant_id");
            item.put("notes",db.queryForList("""
                SELECT created_at,body,reason_code FROM application_notes WHERE application_id=? ORDER BY created_at DESC
                """,id));
        }
        item.put("role",actor.role());
        item.put("interviews",interviews.history(id,actor.id(),actor.role().equals("CANDIDATE")));
        item.put("offers",offers.history(id,actor.role().equals("CANDIDATE")));
        item.put("cancellations",offers.requests(id,actor.id()));
        if(actor.role().equals("RECRUITER"))
            item.put("quota",db.queryForMap("""
                SELECT headcount,(SELECT count(*) FROM applications WHERE job_id=j.id AND state='HIRED') AS hired
                FROM jobs j WHERE j.id=?
                """,item.get("job_id")));
        item.put("jd",db.queryForMap("SELECT * FROM jd_content WHERE id=?",item.get("submitted_version_id")));
        if(!item.get("submitted_version_id").equals(item.get("effective_version_id")))
            item.put("effective",db.queryForMap("SELECT * FROM jd_content WHERE id=?",item.get("effective_version_id")));
        var proposed=db.queryForList("""
            SELECT t.id AS target,j.* FROM job_change_acknowledgements t JOIN jd_content j ON j.id=t.proposed_version_id
            WHERE t.application_id=? AND t.state='PENDING'
            """,id);
        if(!proposed.isEmpty()) item.put("proposal",proposed.get(0));
        item.put("documents",db.queryForList("""
            SELECT d.id,d.document_type,d.purpose,d.due_at,t.original_name,d.response_link,
                CASE WHEN d.state='PENDING' AND due_at<=clock_timestamp() THEN 'EXPIRED' ELSE d.state END AS state
            FROM document_requests d LEFT JOIN document_attachments t ON t.request_id=d.id
            WHERE d.application_id=? ORDER BY d.created_at DESC
            """,id));
        item.put("history",db.queryForList("""
            SELECT seq,to_state,created_at,public_message FROM application_history WHERE application_id=? ORDER BY seq
            """,id));
        if (!actor.equals(identity.actor(secret)) || !db.queryForObject(
            "SELECT EXISTS(SELECT FROM readable_submissions WHERE id=? AND rev=? AND "+scope(actor)+")",Boolean.class,id,item.get("rev"),actor.id()))
            throw missing();
        service.audit(actor.id(),id,"VIEW_APPLICATION",UUID.randomUUID());
        return item;
    }

    @GetMapping("/{id}/preview")
    ResponseEntity<byte[]> preview(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id) {
        Actor actor=identity.actor(secret);
        String scope=scope(actor);
        var rows=db.queryForList("SELECT applicant,file_id FROM readable_submissions WHERE id=? AND "+scope,id,actor.id());
        if (rows.isEmpty()) throw missing();
        UUID file=(UUID)rows.get(0).get("file_id");
        byte[] bytes=files.read((UUID)rows.get(0).get("applicant"),file);
        String media=db.queryForObject("SELECT media_type FROM files WHERE id=?",String.class,file);
        if (!"application/pdf".equals(media)) {
            bytes=files.previewDocx(bytes).getBytes(StandardCharsets.UTF_8);
            media="text/plain;charset=UTF-8";
        }
        if (!actor.equals(identity.actor(secret)) || db.update("""
            INSERT INTO file_access_log(actor_id,file_id,application_id,action,decision,reason_code)
            SELECT ?,s.file_id,s.id,'PREVIEW','ALLOW','SUBMITTED_VERSION'
            FROM readable_submissions s JOIN files f ON f.id=s.file_id
            WHERE s.id=? AND s.file_id=? AND f.state='READY' AND f.deleted_at IS NULL AND
            """+scope,actor.id(),id,file,actor.id())!=1) throw missing();
        return ResponseEntity.ok().header("Content-Disposition","inline")
            .header("X-Content-Type-Options","nosniff").cacheControl(CacheControl.noStore())
            .contentType(MediaType.parseMediaType(media)).body(bytes);
    }

    private ResponseStatusException missing() {return new ResponseStatusException(NOT_FOUND,"Không tìm thấy đơn trong phạm vi của bạn.");}

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",ex.getReason()));
    }
}
