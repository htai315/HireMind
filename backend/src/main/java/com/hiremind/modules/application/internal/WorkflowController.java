package com.hiremind.modules.application.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.interview.api.InterviewBook;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import com.hiremind.modules.storage.api.ResumeFiles;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static com.hiremind.modules.application.internal.SubmissionService.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1/applications/{id}")
@Profile("!worker")
class WorkflowController {
    private final JdbcTemplate db;
    private final WorkIdentity identity;
    private final SubmissionService service;
    private final ResumeFiles files;
    private static final Set<String> REASONS=Set.of("SKILL_MISMATCH","EXPERIENCE_MISMATCH","SALARY_MISMATCH",
        "LOCATION_MISMATCH","INTERVIEW_RESULT","POSITION_FILLED","POSITION_CANCELLED","OTHER");

    private final InterviewBook interviews;
    private final ApplicationLock locks;
    WorkflowController(JdbcTemplate db,WorkIdentity identity,SubmissionService service,ResumeFiles files,InterviewBook interviews,ApplicationLock locks) {
        this.locks=locks;
        this.interviews=interviews;
        this.db=db;this.identity=identity;this.service=service;this.files=files;
    }

    record Replace(UUID jobId,UUID jobVersionId,UUID resumeVersionId,String email,String phone,String coverLetter,
                   Boolean confirmed,Boolean recruiterAnalysisAllowed,String policyVersion,Long expectedRev) {}
    record Change(Long expectedRev,String action,String note,String reason,String message,Boolean confirmed,
                  UUID target,String purpose,String documentType,Instant dueAt) {}
    record Withdraw(Long expectedRev) {}
    record Link(Long expectedRev,String url) {}

    @PostMapping("/replace-resume")
    @ResponseStatus(CREATED)
    Receipt replace(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                    @RequestHeader("Idempotency-Key") UUID key,@RequestBody Replace r) {
        return service.submit(secret,key,new Submit(r.jobId,r.jobVersionId,r.resumeVersionId,r.email,r.phone,
            r.coverLetter,r.confirmed,r.recruiterAnalysisAllowed,r.policyVersion),id,r.expectedRev);
    }

    private static void eligible(boolean ok) {
        if(!ok) throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy đơn hoặc bạn không còn quyền xử lý.");
    }
    private static String required(String value,int max) {
        if(value==null || value.isBlank() || value.length()>max || value.indexOf(0)>=0)
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Kiểm tra nội dung và giới hạn ký tự.");
        return value.strip();
    }
    private Actor actor(String secret,String role) {
        Actor a=identity.actor(secret);
        if(!role.equals(a.role())) throw new ResponseStatusException(FORBIDDEN,"Hãy kiểm tra vai trò đang dùng.");
        return a;
    }

    @PostMapping("/withdraw")
    @Transactional
    Map<String,Object> withdraw(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID key,@RequestBody Withdraw input) {
        Actor user=actor(secret,"CANDIDATE");
        require(input.expectedRev()!=null,"Thiếu phiên bản đơn.");
        String hash=service.fingerprint(List.of(id,input.expectedRev()));
        // Serialize publication with withdrawal even if the posting is no longer public.
        eligible(!db.queryForList("""
            SELECT j.id FROM jobs j JOIN applications a ON a.job_id=j.id JOIN candidates c ON c.id=a.candidate_id
            WHERE c.user_id=? AND a.id=? FOR SHARE OF j
            """,user.id(),id).isEmpty());
        eligible(!db.queryForList("""
            SELECT c.id FROM candidates c JOIN applications a ON a.candidate_id=c.id
            WHERE c.user_id=? AND a.id=? FOR UPDATE OF c
            """,user.id(),id).isEmpty());
        var receipts=db.queryForList("""
            SELECT fingerprint FROM command_receipts WHERE actor_id=? AND operation='withdrawApplication' AND request_key=?
            """,String.class,user.id(),key.toString());
        if (receipts.isEmpty()) {
            String state=locks.lock(secret,user,id,input.expectedRev(),true);
            require(Set.of("APPLIED","REVIEWING","SHORTLISTED","INTERVIEW_SCHEDULED","INTERVIEWED","OFFER_REVIEW").contains(state),"Bước hiện tại không cho phép rút đơn.");
            service.close(user.id(),id,"WITHDRAWN","Ứng viên đã rút đơn",true);
            db.update("""
                INSERT INTO command_receipts(actor_id,operation,request_key,fingerprint,application_id,response_code,result_ref)
                VALUES (?,'withdrawApplication',?,?,?,200,?)
                """,user.id(),key.toString(),hash,id,id);
        } else require(receipts.get(0).equals(hash),"Mã rút đơn đã được dùng cho yêu cầu khác.");
        return Map.of("applicationId",id,"state","WITHDRAWN","rev",input.expectedRev()+1);
    }

    @PostMapping("/interviews")
    @Transactional
    @ResponseStatus(NO_CONTENT)
    void interview(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
                   @RequestBody InterviewBook.Command command) {
        var a=identity.actor(secret);
        if(!Set.of("CANDIDATE","RECRUITER").contains(a.role()))
            throw new ResponseStatusException(FORBIDDEN,"Kiểm tra vai trò đang dùng.");
        String state=locks.lock(secret,a,id,command.expectedRev(),false);
        var result=interviews.change(id,state,a.id(),a.role(),command);
        service.step(a.id(),id,result.event(),result.state(),result.message(),true);
    }

    @PostMapping("/actions")
    @Transactional
    void change(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,@RequestBody Change c) {
        String action=required(c.action(),40);
        boolean candidate=Set.of("ACCEPT_JD","DECLINE_JD","DECLINE_DOCUMENT").contains(action);
        var a=actor(secret,candidate?"CANDIDATE":"RECRUITER");
        String state=locks.lock(secret,a,id,c.expectedRev(),false);
        require(Set.of("APPLIED","REVIEWING","SHORTLISTED","INTERVIEW_SCHEDULED","INTERVIEWED","OFFER_REVIEW").contains(state),"Đơn đã chuyển bước.");
        switch(action) {
            case "NOTE" -> {
                note(id,a.id(),null,required(c.note(),2000));
                db.update("UPDATE applications SET rev=rev+1 WHERE id=?",id);
                service.audit(a.id(),id,"ADD_NOTE",UUID.randomUUID());
            }
            case "REVIEW","SHORTLIST" -> {
                boolean review=action.equals("REVIEW");
                require(state.equals(review?"APPLIED":"REVIEWING"),"Không được bỏ qua bước xét hồ sơ.");
                service.step(a.id(),id,review?"ReviewStarted":"Shortlisted",review?"REVIEWING":"SHORTLISTED",
                    review?"Nhà tuyển dụng bắt đầu xem xét":"Đã qua vòng hồ sơ",true);
            }
            case "REJECT" -> {
                require(!state.equals("APPLIED") && Boolean.TRUE.equals(c.confirmed()),"Hãy xem xét hồ sơ và xác nhận từ chối.");
                String reason=required(c.reason(),40);
                require(REASONS.contains(reason),"Chọn lý do từ chối.");
                note(id,a.id(),reason,c.note()==null||c.note().isBlank()?null:required(c.note(),2000));
                String reply=c.message()==null||c.message().isBlank()
                    ?"Hồ sơ chưa được chọn cho vị trí này.":required(c.message(),1500);
                service.close(a.id(),id,"REJECTED",reply,true);
            }
            case "REQUEST" -> {
                require(c.dueAt()!=null && c.dueAt().isAfter(Instant.now()),"Hạn bổ sung phải ở tương lai.");
                String type=required(c.documentType(),100);
                db.update("""
                    INSERT INTO document_requests(application_id,requester_id,document_type,purpose,due_at)
                    VALUES (?,?,?,?,?)
                    """,id,a.id(),type,required(c.purpose(),500),Timestamp.from(c.dueAt()));
                service.step(a.id(),id,"DocumentRequested",null,"Yêu cầu bổ sung "+type,true);
            }
            case "CANCEL_DOCUMENT","DECLINE_DOCUMENT" -> {
                finishDocument(id,c.target(),candidate?"DECLINED":"CANCELLED");
                service.step(a.id(),id,candidate?"DocumentDeclined":"DocumentCancelled",null,
                    candidate?"Ứng viên từ chối bổ sung":"Nhà tuyển dụng đã hủy yêu cầu bổ sung",true);
            }
            case "ACCEPT_JD","DECLINE_JD" -> {
                boolean accepted=action.equals("ACCEPT_JD");
                require(db.update("""
                    UPDATE job_change_acknowledgements SET state=?,actor_id=?,responded_at=clock_timestamp(),rev=rev+1
                    WHERE id=? AND application_id=? AND state='PENDING'
                    """,accepted?"ACCEPTED":"DECLINED",a.id(),c.target(),id)==1,"Bản JD đề nghị đã thay đổi.");
                if(accepted) service.revokeAnalysis(id);
                service.step(a.id(),id,accepted?"TermsAccepted":"TermsDeclined",null,
                    accepted?"Đã đồng ý điều kiện JD mới":"Giữ điều kiện JD đã xác nhận",true);
            }
            default -> throw new ResponseStatusException(BAD_REQUEST,"Thao tác không hợp lệ.");
        }
    }

    private void note(UUID id,UUID actor,String reason,String body) {
        db.update("INSERT INTO application_notes(application_id,author_id,reason_code,body) VALUES (?,?,?,?)",id,actor,reason,body);
    }
    private void finishDocument(UUID id,UUID target,String state) {
        require(db.update("""
            UPDATE document_requests SET state=?,responded_at=clock_timestamp(),rev=rev+1
            WHERE id=? AND application_id=? AND state='PENDING' AND due_at>clock_timestamp()
            """,state,target,id)==1,"Yêu cầu đã kết thúc hoặc quá hạn.");
    }

    @PostMapping("/documents/{target}/link")
    @Transactional
    void link(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
            @PathVariable UUID target,@RequestBody Link input) {
        var a=actor(secret,"CANDIDATE");
        String url=required(input.url(),2048);
        try {
            var uri=java.net.URI.create(url);
            if(!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost()==null || uri.getRawUserInfo()!=null)
                throw new IllegalArgumentException();
        } catch(IllegalArgumentException invalid) {
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Hãy gửi đường dẫn HTTPS hợp lệ.");
        }
        locks.lock(secret,a,id,input.expectedRev(),false);
        finishDocument(id,target,"SUBMITTED");
        db.update("UPDATE document_requests SET response_link=? WHERE id=?",url,target);
        service.step(a.id(),id,"DocumentSubmitted",null,"Đã gửi liên kết bổ sung",true);
    }

    @PostMapping("/documents/{target}")
    @Transactional
    void upload(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@PathVariable UUID id,
            @PathVariable UUID target,@RequestParam Long expectedRev,@RequestParam MultipartFile file) {
        var a=actor(secret,"CANDIDATE");
        eligible(!db.queryForList("""
            SELECT d.id FROM document_requests d JOIN readable_submissions s ON s.id=d.application_id
            WHERE d.id=? AND s.id=? AND s.applicant=? AND s.recruiter IS NOT NULL
            AND d.state='PENDING' AND d.due_at>clock_timestamp()
            """,target,id,a.id()).isEmpty());
        var data=files.validate(file);
        UUID object=files.supplement(a.id(),data);
        locks.lock(secret,a,id,expectedRev,false);
        finishDocument(id,target,"SUBMITTED");
        db.update("INSERT INTO document_attachments(request_id,file_id,slot,original_name) VALUES (?,?,1,?)",target,object,data.name());
        service.step(a.id(),id,"DocumentSubmitted",null,"Đã gửi tài liệu bổ sung",true);
    }

    private Map<String,Object> attachment(Actor a,UUID id,UUID target) {
        var rows=db.queryForList("""
            SELECT s.applicant,f.id,f.media_type FROM readable_submissions s JOIN document_requests d ON d.application_id=s.id
            JOIN document_attachments t ON t.request_id=d.id JOIN files f ON f.id=t.file_id
            WHERE s.id=? AND d.id=? AND d.state='SUBMITTED' AND s.recruiter IS NOT NULL
              AND ((?='CANDIDATE' AND s.applicant=?) OR (?='RECRUITER' AND s.recruiter=?))
              AND f.owner_id=s.applicant AND f.purpose='SUPPLEMENT' AND f.state='READY' AND f.deleted_at IS NULL
            """,id,target,a.role(),a.id(),a.role(),a.id());
        eligible(!rows.isEmpty());
        return rows.get(0);
    }

    @GetMapping("/documents/{target}")
    ResponseEntity<byte[]> read(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
                                  @PathVariable UUID id,@PathVariable UUID target) {
        Actor a=identity.actor(secret);
        var row=attachment(a,id,target);
        UUID file=(UUID)row.get("id");
        byte[] bytes=files.readSupplement((UUID)row.get("applicant"),file);
        String media=(String)row.get("media_type");
        if(!"application/pdf".equals(media)) {
            bytes=files.previewDocx(bytes).getBytes(StandardCharsets.UTF_8);
            media="text/plain;charset=UTF-8";
        }
        eligible(a.equals(identity.actor(secret)) && file.equals(attachment(a,id,target).get("id")));
        db.update("""
            INSERT INTO file_access_log(actor_id,file_id,application_id,action,decision,reason_code)
            VALUES (?,?,?,'PREVIEW','ALLOW','SUPPLEMENT')
            """,a.id(),file,id);
        return ResponseEntity.ok().header("Content-Disposition","inline").header("X-Content-Type-Options","nosniff")
            .cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(media)).body(bytes);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",ex.getReason()));
    }
}
