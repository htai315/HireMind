package com.hiremind.modules.application.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.candidate.api.CandidateAccess;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("!worker")
class SubmissionService {
    static final String POLICY="recruiter-1";
    private final JdbcTemplate db;
    private final ApplicationEvents events;
    private final CandidateAccess access;
    private final WorkIdentity identity;
    private final TransactionTemplate tx;
    private final ObjectMapper mapper=new ObjectMapper();

    SubmissionService(JdbcTemplate db,CandidateAccess access,WorkIdentity identity,PlatformTransactionManager manager,ApplicationEvents events) {
        this.events=events;
        this.db=db; this.access=access; this.identity=identity;
        tx=new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    record Submit(UUID jobId,UUID jobVersionId,UUID resumeVersionId,String email,String phone,String coverLetter,
                  Boolean confirmed,Boolean recruiterAnalysisAllowed,String policyVersion) {}
    record Receipt(UUID applicationId,long rev,String state,UUID submittedVersionId,UUID effectiveVersionId,UUID resumeVersionId) {}
    record Consent(Boolean allowed,UUID grantId,String policyVersion,UUID jobVersionId) {
        Consent(Boolean allowed,UUID grantId,String policyVersion) {this(allowed,grantId,policyVersion,null);}
    }

    static void require(boolean condition,String reason) {
        if (!condition) throw new ResponseStatusException(CONFLICT,reason);
    }
    private static String optional(String value,int max) {
        if (value==null || value.isBlank()) return null;
        return CandidateAccess.field(value,max);
    }
    private Submit validate(Submit input) {
        if (input.jobId()==null || input.jobVersionId()==null || input.resumeVersionId()==null
            || !Boolean.TRUE.equals(input.confirmed()) || input.recruiterAnalysisAllowed()==null)
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Chọn CV và xác nhận thông tin trước khi nộp.");
        require(POLICY.equals(input.policyVersion()),"Vui lòng xem lại chính sách chia sẻ hiện hành.");
        String phone=optional(input.phone(),40);
        if (phone!=null && !phone.matches("[+0-9() .-]{6,40}"))
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Kiểm tra số điện thoại liên hệ.");
        return new Submit(input.jobId(),input.jobVersionId(),input.resumeVersionId(),identity.normalize(input.email()),
            phone,optional(input.coverLetter(),3000),true,input.recruiterAnalysisAllowed(),POLICY);
    }

    String fingerprint(Object data) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(data)));}
        catch (NoSuchAlgorithmException ex) {throw new IllegalStateException(ex);}
    }

    Receipt submit(String secret,UUID key,Submit input) {
        return submit(secret,key,input,null,null);
    }

    Receipt submit(String secret,UUID key,Submit input,UUID replacement,Long rev) {
        UUID user=access.user(secret);
        Submit data=validate(input);
        require(replacement==null || rev!=null,"Thiếu phiên bản đơn.");
        String hash=replacement==null?fingerprint(data):fingerprint(List.of(replacement,rev,data));
        for (int attempt=1;;attempt++) {
            try {
                return tx.execute(status->write(secret,user,key,hash,data,replacement,rev));
            } catch (PessimisticLockingFailureException ex) {
                if (attempt==3) throw new ResponseStatusException(CONFLICT,"Dữ liệu đang được cập nhật. Hãy gửi lại cùng lần xác nhận.");
            } catch (DataIntegrityViolationException ex) {
                throw new ResponseStatusException(CONFLICT,"Không thể nộp. Hãy kiểm tra đơn đã gửi, tin và CV.");
            }
        }
    }

    private Receipt existing(UUID user,UUID key,String hash,String operation) {
        var rows=db.queryForList("""
            SELECT r.fingerprint,a.id,a.submitted_version_id,a.resume_version_id
            FROM command_receipts r JOIN applications a ON a.id=r.application_id
            JOIN candidates c ON c.id=a.candidate_id AND c.user_id=r.actor_id
            WHERE r.actor_id=? AND r.operation=? AND r.request_key=?
            """,user,operation,key.toString());
        if (rows.isEmpty()) return null;
        var row=rows.get(0);
        require(hash.equals(row.get("fingerprint")),"Mã lần gửi này đã được dùng cho nội dung khác.");
        UUID jd=(UUID)row.get("submitted_version_id");
        return new Receipt((UUID)row.get("id"),1,"APPLIED",jd,jd,(UUID)row.get("resume_version_id"));
    }

    private Receipt write(String secret,UUID user,UUID key,String hash,Submit data,UUID replacement,Long rev) {
        String operation=replacement==null?"submitApplication":"replaceResume";
        require(user.equals(access.user(secret)),"Phiên đã thay đổi.");
        Receipt replay=existing(user,key,hash,operation);
        if (replay!=null) return replay;
        UUID candidate=access.find(user);
        if (candidate==null) throw CandidateAccess.missing();
        db.queryForObject("SELECT lock_submission_scope(?,?)",Object.class,data.jobId(),candidate);
        // READ COMMITTED takes a fresh snapshot after lock acquisition, including a competing request's receipt.
        require(user.equals(access.user(secret)),"Phiên đã thay đổi.");
        replay=existing(user,key,hash,operation);
        if (replay!=null) return replay;
        var jobs=db.queryForList("""
            SELECT p.version_id,p.company,rc.user_id FROM public_jobs p JOIN recruiting_companies rc
                ON rc.company_id=p.company_id WHERE p.id=?
            """,data.jobId());
        require(!jobs.isEmpty(),"Tin không còn nhận hồ sơ.");
        var job=jobs.get(0);
        if (user.equals(job.get("user_id"))) throw new ResponseStatusException(FORBIDDEN,"Bạn đang phụ trách tin này.");
        require(data.jobVersionId().equals(job.get("version_id")),"JD đã thay đổi. Hãy xem và xác nhận lại bản mới.");
        if (db.queryForList("""
            SELECT v.id FROM resume_versions v JOIN resumes r ON v.resume_id=r.id JOIN files f ON f.id=v.file_id
            WHERE v.id=? AND v.candidate_id=? AND r.archived_at IS NULL AND f.owner_id=?
            AND f.state='READY' AND f.deleted_at IS NULL AND f.purpose='RESUME' FOR SHARE OF r,f
            """,data.resumeVersionId(),candidate,user).isEmpty())
            throw new ResponseStatusException(NOT_FOUND,"Phiên bản CV không còn trong thư viện của bạn.");
        var previous=db.queryForList("""
            SELECT a.id,a.state,a.rev,a.resume_version_id FROM applications a
            WHERE a.candidate_id=? AND a.job_id=? AND NOT EXISTS(SELECT FROM applications b WHERE b.previous_id=a.id)
            FOR UPDATE OF a
            """,candidate,data.jobId());
        UUID prior=previous.isEmpty()?null:(UUID)previous.get(0).get("id");
        if (replacement!=null) {
            require(replacement.equals(prior) && "APPLIED".equals(previous.get(0).get("state"))
                && rev.equals(previous.get(0).get("rev")),"Đơn đã chuyển bước. Hãy xem lại trước khi thay CV.");
            require(!data.resumeVersionId().equals(previous.get(0).get("resume_version_id")),"Hãy chọn một phiên bản CV khác.");
            close(user,prior,"WITHDRAWN","Đã rút để thay CV",false);
        } else {
            require(prior==null || "WITHDRAWN".equals(previous.get(0).get("state")),
                "Chỉ có thể nộp lại sau khi rút đơn. Xem lại trong Đơn đã gửi.");
        }
        UUID id=db.queryForObject("""
            INSERT INTO applications(candidate_id,job_id,resume_version_id,submitted_version_id,previous_id)
            VALUES (?,?,?,?,?) RETURNING id
            """,UUID.class,candidate,data.jobId(),data.resumeVersionId(),data.jobVersionId(),prior);
        db.update("""
            INSERT INTO application_snapshots(application_id,email,phone,cover_letter,shared_fields)
            VALUES (?,?,?,?,jsonb_build_object('company',?::text))
            """,id,data.email(),data.phone(),data.coverLetter(),job.get("company"));
        db.update("""
            INSERT INTO application_history(application_id,seq,actor_id,event_type,to_state,public_message)
            VALUES (?,1,?,'ApplicationSubmitted','APPLIED','Đã nhận hồ sơ')
            """,id,user);
        consent(id,candidate,data.recruiterAnalysisAllowed()?"GRANT":"DENY",null);
        audit(user,id,replacement==null?"SUBMIT_APPLICATION":"REPLACE_RESUME",key);
        emit(replacement==null?"ApplicationSubmitted":"ApplicationReplaced","Application",id,1,"Notification","Analytics");
        db.update("""
            INSERT INTO command_receipts(actor_id,operation,request_key,fingerprint,application_id,response_code,result_ref)
            VALUES (?,?,?,?,?,201,?)
            """,user,operation,key.toString(),hash,id,id);
        return new Receipt(id,1,"APPLIED",data.jobVersionId(),data.jobVersionId(),data.resumeVersionId());
    }

    void revokeAnalysis(UUID id) {
        var grants=db.queryForList("SELECT id,candidate_id FROM consent_grants WHERE application_id=? AND revoked_at IS NULL",id);
        for (var row:grants) consent(id,(UUID)row.get("candidate_id"),"REVOKE",(UUID)row.get("id"));
    }

    // All callers hold the application row. Replacements emit only one business notification.
    long close(UUID actor,UUID id,String state,String message,boolean notify) {
        return close(actor,id,state,message,notify,state.equals("WITHDRAWN")?"ApplicationWithdrawn":"ApplicationRejected");
    }
    long close(UUID actor,UUID id,String state,String message,boolean notify,String event) {
        revokeAnalysis(id);
        db.update("""
            UPDATE document_requests SET state=CASE WHEN due_at<=clock_timestamp() THEN 'EXPIRED' ELSE 'CANCELLED' END,
                rev=rev+1 WHERE application_id=? AND state='PENDING'
            """,id);
        db.update("UPDATE job_change_acknowledgements SET state='SUPERSEDED',rev=rev+1 WHERE application_id=? AND state='PENDING'",id);
        db.update("DELETE FROM offers WHERE application_id=? AND state='DRAFT'",id);
        return step(actor,id,event,state,message,notify);
    }

    long step(UUID actor,UUID id,String event,String target,String message,boolean notify) {
        return events.step(actor,id,event,target,message,notify);
    }

    void changeConsent(String secret,UUID id,Consent input) {
        if (input.allowed()==null || !POLICY.equals(input.policyVersion()))
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Kiểm tra lựa chọn và chính sách.");
        tx.executeWithoutResult(status->{
            UUID user=access.user(secret),candidate=access.find(user);
            var rows=db.queryForList("SELECT id FROM applications WHERE id=? AND candidate_id=? FOR UPDATE",id,candidate);
            if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy đơn.");
            var row=db.queryForMap("SELECT grant_id,recruiter,submitted_version_id,effective_jd(id) AS effective FROM readable_submissions WHERE id=?",id);
            UUID active=(UUID)row.get("grant_id");
            if (input.allowed()) {
                require(row.get("effective").equals(input.jobVersionId()==null?row.get("submitted_version_id"):input.jobVersionId()),
                    "Điều kiện JD đã thay đổi. Hãy kiểm tra lại trước khi cấp quyền.");
                require(active==null && input.grantId()==null && row.get("recruiter")!=null,"Đơn không thể cấp quyền mới.");
                consent(id,candidate,"GRANT",null);
            } else {
                require(active!=null && active.equals(input.grantId()),"Quyền đã thay đổi. Hãy tải lại đơn.");
                consent(id,candidate,"REVOKE",active);
            }
            audit(user,id,input.allowed()?"GRANT_ANALYSIS":"REVOKE_ANALYSIS",UUID.randomUUID());
        });
    }

    private void consent(UUID id,UUID candidate,String action,UUID grant) {
        if (action.equals("GRANT")) {
            grant=db.queryForObject("""
                INSERT INTO consent_grants(candidate_id,purpose,scope_key,application_id,resume_version_id,job_version_id,policy_version)
                SELECT candidate_id,'RECRUITER_ANALYSIS',id::text,id,resume_version_id,effective_jd(id),?
                FROM applications WHERE id=? AND candidate_id=? RETURNING id
                """,UUID.class,POLICY,id,candidate);
        } else if (action.equals("REVOKE")) {
            require(db.update("""
                UPDATE consent_grants SET revoked_at=clock_timestamp(),rev=rev+1
                WHERE id=? AND application_id=? AND candidate_id=? AND revoked_at IS NULL
                """,grant,id,candidate)==1,"Quyền đã thay đổi.");
            emit("ConsentRevoked","ConsentGrant",grant,2,"AI");
        }
        db.update("""
            INSERT INTO consent_events(candidate_id,grant_id,purpose,action,scope_key,policy_version)
            VALUES (?,?,'RECRUITER_ANALYSIS',?,?,?)
            """,candidate,grant,action,id.toString(),POLICY);
    }

    void audit(UUID user,UUID id,String action,UUID key) {events.audit(user,id,action,key);}
    void emit(String event,String type,UUID resource,long rev,String... consumers) {
        events.emit(event,type,resource,rev,consumers);
    }
}
