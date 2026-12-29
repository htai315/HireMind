package com.hiremind.modules.application.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import com.hiremind.modules.offer.api.OfferBook;
import com.hiremind.modules.offer.api.OfferBook.*;
import com.hiremind.modules.storage.api.ResumeFiles;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static com.hiremind.modules.application.internal.SubmissionService.require;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/applications")
class OfferController {
    private final JdbcTemplate db;
    private final ApplicationLock locks;
    private final WorkIdentity identity;
    private final SubmissionService service;
    private final OfferBook book;
    private final ResumeFiles files;
    private final ObjectMapper mapper=new ObjectMapper();

    OfferController(JdbcTemplate db,ApplicationLock locks,WorkIdentity identity,SubmissionService service,
                    OfferBook book,ResumeFiles files){
        this.db=db;this.locks=locks;this.identity=identity;this.service=service;this.book=book;this.files=files;
    }
    private Actor actor(String secret,String... roles){
        Actor a=identity.actor(secret);
        if(!List.of(roles).contains(a.role()))throw new ResponseStatusException(FORBIDDEN,"Kiểm tra vai trò đang dùng.");
        return a;
    }

    @PostMapping("/{id}/offers/draft")
    @Transactional
    Map<String,UUID> draft(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                   @RequestPart Issue data,@RequestPart(required=false) MultipartFile file) {
        var who=actor(secret,"RECRUITER");
        String state=locks.lock(secret,who,id,data.expectedApplicationRev(),false);
        ResumeFiles.Upload upload=file==null?null:files.validate(file);
        UUID object=upload==null?null:files.letter(who.id(),upload);
        UUID draft=book.prepare(id,state,data,object,upload==null?null:upload.name(),who.id(),false);
        db.update("UPDATE applications SET rev=rev+1 WHERE id=?",id);
        service.audit(who.id(),id,"OfferDraftSaved",UUID.randomUUID());
        return Map.of("offerId",draft);
    }

    @PostMapping("/{id}/offers")
    @Transactional
    ResponseEntity<?> send(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                   @RequestHeader("Idempotency-Key") UUID key,@RequestBody Issue data) {
        return run(secret,id,"sendOffer",null,key,data,null);
    }
    @PostMapping("/{id}/offers/{offer}/response")
    @Transactional
    ResponseEntity<?> respond(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                    @PathVariable UUID offer,@RequestHeader("Idempotency-Key") UUID key,@RequestBody Decision data) {
        return run(secret,id,"respondOffer",offer,key,null,data);
    }
    @PostMapping("/{id}/offers/{offer}/revoke")
    @Transactional
    ResponseEntity<?> revoke(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                    @PathVariable UUID offer,@RequestHeader("Idempotency-Key") UUID key,@RequestBody Decision data) {
        return run(secret,id,"revokeOffer",offer,key,null,data);
    }
    @PostMapping("/{id}/offers/{offer}/cancellations")
    @Transactional
    ResponseEntity<?> cancel(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                    @PathVariable UUID offer,@RequestHeader("Idempotency-Key") UUID key,@RequestBody Decision data) {
        return run(secret,id,"cancelAfterAcceptance",offer,key,null,data);
    }
    @PostMapping("/{id}/cancellations/{request}/response")
    @Transactional
    ResponseEntity<?> reply(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                    @PathVariable UUID request,@RequestHeader("Idempotency-Key") UUID key,@RequestBody Decision data) {
        return run(secret,id,"respondCancellation",request,key,null,data);
    }
    @PostMapping("/{id}/hire")
    @Transactional
    ResponseEntity<?> hire(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                    @RequestHeader("Idempotency-Key") UUID key,@RequestBody Decision data) {
        return run(secret,id,"confirmHire",data.offerId(),key,null,data);
    }

    private ResponseEntity<?> run(String secret,UUID id,String operation,UUID target,UUID key,Issue issue,Decision decision) {
        Actor a=actor(secret,"CANDIDATE","RECRUITER");
        boolean candidate=a.role().equals("CANDIDATE");
        if(operation.equals("respondOffer")?!candidate:candidate && !Set.of("cancelAfterAcceptance","respondCancellation").contains(operation))
            throw new ResponseStatusException(FORBIDDEN,"Thao tác không dành cho vai trò này.");
        String hash=service.fingerprint(Arrays.asList(id,target,issue,decision,a.role()));
        db.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,a.id()+operation+key);
        var replay=db.queryForList("""
            SELECT fingerprint,application_id,response_code,offer_result::text AS result FROM command_receipts
            WHERE actor_id=? AND operation=? AND request_key=?
            """,a.id(),operation,key.toString());
        if(!replay.isEmpty()){
            var prior=replay.get(0);
            require(hash.equals(prior.get("fingerprint")),"Mã yêu cầu đã được dùng cho nội dung khác.");
            String scope=candidate?"SELECT id FROM readable_submissions WHERE id=? AND applicant=?":
                "SELECT id FROM readable_submissions WHERE id=? AND recruiter=? UNION SELECT id FROM closed_application_log WHERE id=? AND recruiter=?";
            if(db.queryForList(scope,candidate?new Object[]{id,a.id()}:new Object[]{id,a.id(),id,a.id()}).isEmpty())throw missing();
            return ResponseEntity.status((Integer)prior.get("response_code")).body(mapper.readTree((String)prior.get("result")));
        }
        String phase=locks.lock(secret,a,id,issue==null?decision.expectedApplicationRev():issue.expectedApplicationRev(),false);
        Change change;
        if(issue!=null){
            UUID sent=book.prepare(id,phase,issue,null,null,a.id(),true);
            change=new Change("OfferSent","OFFERED","Công ty đã gửi đề nghị nhận việc",sent,false);
        } else change=book.decide(id,phase,a.id(),a.role(),operation,target,decision);
        apply(id,a.id(),change);
        // Commit the expiry transition even when the command itself arrived too late.
        if(change.late())return ResponseEntity.status(CONFLICT).body(Map.of("message","Hạn trả lời đã qua. Hãy tải lại đơn."));
        int code=issue!=null || operation.equals("cancelAfterAcceptance")?201:200;
        var application=db.queryForMap("""
            SELECT id AS "applicationId",rev,state,submitted_version_id AS "submittedVersionId",
                effective_jd(id) AS "effectiveVersionId",resume_version_id AS "resumeVersionId" FROM applications WHERE id=?
            """,id);
        boolean request=Set.of("cancelAfterAcceptance","respondCancellation").contains(operation);
        Map<String,Object> result=operation.equals("confirmHire")?application:db.queryForMap(request?
            "SELECT id AS \"requestId\",rev,state FROM offer_cancellations WHERE id=?":
            "SELECT id AS \"offerId\",rev AS \"offerRev\",state,expires_at AS \"expiresAt\" FROM offers WHERE id=?",change.resource());
        if(result!=application)result.put("application",application);
        if(result.get("expiresAt") instanceof java.sql.Timestamp t)result.put("expiresAt",t.toInstant().toString());
        String json=mapper.writeValueAsString(result);
        db.update("""
            INSERT INTO command_receipts(actor_id,operation,request_key,fingerprint,application_id,response_code,result_ref,offer_result)
            VALUES (?,?,?,?,?,?,?,?::jsonb)
            """,a.id(),operation,key.toString(),hash,id,code,change.resource(),json);
        return ResponseEntity.status(code).body(mapper.readTree(json));
    }

    private void apply(UUID app,UUID actor,Change change){
        if(change.target()!=null && Set.of("OFFER_DECLINED","HIRED","CANCELLED_AFTER_ACCEPTANCE").contains(change.target()))
            service.close(actor,app,change.target(),change.message(),true,change.event());
        else service.step(change.late()?null:actor,app,change.event(),change.target(),change.message(),true);
    }

    private ResponseStatusException missing(){
        return new ResponseStatusException(NOT_FOUND,"Không tìm thấy tài liệu hoặc bạn không còn quyền truy cập.");
    }
    private Map<String,Object> attachment(Actor a,UUID id,UUID offer) {
        var rows=db.queryForList("""
            SELECT f.id,f.owner_id,f.media_type FROM offers o JOIN readable_submissions s ON s.id=o.application_id
            JOIN offer_letters l ON l.application_id=s.id AND l.file_id=o.letter_id
            JOIN files f ON f.id=l.file_id AND f.owner_id=l.uploader
            WHERE o.id=? AND s.id=? AND s.recruiter IS NOT NULL AND f.purpose='OFFER'
              AND f.state='READY' AND f.deleted_at IS NULL
              AND ((?='CANDIDATE' AND s.applicant=? AND o.state<>'DRAFT') OR (?='RECRUITER' AND s.recruiter=?))
            """,offer,id,a.role(),a.id(),a.role(),a.id());
        if(rows.isEmpty())throw missing();
        return rows.get(0);
    }
    @GetMapping("/{id}/offers/{offer}/letter")
    ResponseEntity<byte[]> letter(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                                  @PathVariable UUID offer) {
        Actor a=actor(secret,"CANDIDATE","RECRUITER");
        var row=attachment(a,id,offer);
        UUID file=(UUID)row.get("id");
        byte[] bytes=files.readLetter((UUID)row.get("owner_id"),file);
        String media=(String)row.get("media_type");
        if(!"application/pdf".equals(media)){
            bytes=files.previewDocx(bytes).getBytes(StandardCharsets.UTF_8);
            media="text/plain;charset=UTF-8";
        }
        if(!a.equals(identity.actor(secret)) || !file.equals(attachment(a,id,offer).get("id")))throw missing();
        db.update("""
            INSERT INTO file_access_log(actor_id,file_id,application_id,action,decision,reason_code)
            VALUES (?,?,?,'PREVIEW','ALLOW','OFFER')
            """,a.id(),file,id);
        return ResponseEntity.ok().header("Content-Disposition","inline").header("X-Content-Type-Options","nosniff")
            .cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(media)).body(bytes);
    }

    private Actor reviewer(String secret){
        Actor a=actor(secret,"ADMIN");
        if(db.queryForList("""
            SELECT id FROM admin_permissions WHERE user_id=? AND permission='OFFER_REVIEW' AND revoked_at IS NULL FOR SHARE
            """,a.id()).isEmpty())throw new ResponseStatusException(FORBIDDEN,"Thiếu quyền xử lý yêu cầu hủy.");
        return a;
    }

    @GetMapping("/offer-cases")
    List<Map<String,Object>> cases(@CookieValue(value="HM_SESSION",defaultValue="") String secret){
        var a=reviewer(secret);
        return db.queryForList("""
            SELECT c.id,c.rev,c.application_id,c.proposer,c.reason,c.reply,t.cause,t.opened_at,t.withdrawal_requested_at
            FROM offer_cases t JOIN offer_cancellations c ON c.id=t.request_id
            JOIN readable_submissions s ON s.id=c.application_id
            WHERE t.resolved_at IS NULL AND s.applicant<>? AND c.creator<>? AND s.recruiter IS DISTINCT FROM ?
            ORDER BY t.opened_at
            """,a.id(),a.id(),a.id());
    }

    @PostMapping("/offer-cases/{request}")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void resolve(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID request,@RequestBody Finding data){
        var actor=reviewer(secret);
        var rows=db.queryForList("""
            SELECT a.id FROM applications a JOIN offer_cancellations c ON a.id=c.application_id
            JOIN readable_submissions s ON s.id=a.id WHERE c.id=? AND s.applicant<>? AND c.creator<>?
              AND s.recruiter IS DISTINCT FROM ? AND a.state='OFFER_ACCEPTED' FOR UPDATE OF a
            """,UUID.class,request,actor.id(),actor.id(),actor.id());
        if(rows.isEmpty())throw missing();
        UUID id=rows.get(0);
        apply(id,actor.id(),book.resolve(id,actor.id(),request,data));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",ex.getReason()));
    }
}
