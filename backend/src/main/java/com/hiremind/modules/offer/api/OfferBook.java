package com.hiremind.modules.offer.api;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class OfferBook {
    public record Terms(String position,String location,String compensation,String conditions,LocalDate startDate) {}
    public record Issue(Long expectedApplicationRev,UUID effectiveJobVersionId,Terms terms,UUID letterId,Instant expiresAt) {}
    public record Decision(Long expectedApplicationRev,Long expectedOfferRev,Long expectedRequestRev,UUID offerId,String decision,String reason) {}
    public record Finding(Long expectedRequestRev,String resolution,String finding,String candidateView,String companyView) {}
    public record Change(String event,String target,String message,UUID resource,boolean late) {}
    private record Offer(UUID id,String state,long rev,Instant expires) {}
    private record Cancellation(UUID id,String state,String proposer,long rev,Instant due) {}
    private final JdbcTemplate db;
    public OfferBook(JdbcTemplate db){this.db=db;}

    private static void check(boolean ok) {
        if(!ok)throw new ResponseStatusException(CONFLICT,"Đề nghị hoặc đơn đã thay đổi. Hãy tải lại để xem bản mới nhất.");
    }
    private static void allowed(boolean ok) {
        if(!ok)throw new ResponseStatusException(FORBIDDEN,"Bạn không có quyền thực hiện thao tác này.");
    }
    private static void valid(boolean ok,String hint){
        if(!ok)throw new ResponseStatusException(UNPROCESSABLE_CONTENT,hint);
    }
    private static String text(String s,int max) {
        valid(s!=null && !s.isBlank() && s.indexOf(0)<0 && s.length()<=max,"Kiểm tra nội dung và giới hạn ký tự.");
        return s.strip();
    }
    private Offer latest(UUID app){
        return db.query("""
            SELECT id,state,rev,expires_at FROM offers WHERE application_id=? AND state<>'DRAFT'
            ORDER BY version_no DESC LIMIT 1 FOR UPDATE
            """,(r,n)->new Offer(r.getObject(1,UUID.class),r.getString(2),r.getLong(3),r.getTimestamp(4).toInstant()),app)
            .stream().findFirst().orElse(null);
    }
    private Cancellation current(UUID app) {
        return db.query("""
            SELECT id,state,proposer,rev,due_at FROM offer_cancellations WHERE application_id=?
              AND state IN ('PENDING','UNDER_REVIEW') FOR UPDATE
            """,(r,n)->new Cancellation(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getLong(4),r.getTimestamp(5).toInstant()),app)
            .stream().findFirst().orElse(null);
    }

    // The caller holds the application lock. Only an unpublished draft can be edited.
    @Transactional(propagation=Propagation.MANDATORY)
    public UUID prepare(UUID app,String phase,Issue c,UUID file,String name,UUID actor,boolean send) {
        check(Set.of("SHORTLISTED","INTERVIEWED","OFFER_REVIEW").contains(phase));
        check(db.queryForObject("SELECT effective_jd(?)",UUID.class,app).equals(c.effectiveJobVersionId()));
        Terms t=c.terms();
        valid(t!=null && t.startDate()!=null && t.startDate().getYear()>=1 && t.startDate().getYear()<=9999,
            "Hãy nhập ngày bắt đầu.");
        valid(c.expiresAt()!=null && c.expiresAt().isAfter(Instant.now()) && c.expiresAt().isBefore(Instant.parse("+10000-01-01T00:00:00Z")),
            "Hạn trả lời phải ở tương lai.");
        if(file!=null)db.update("INSERT INTO offer_letters(file_id,application_id,uploader,name) VALUES (?,?,?,?)",file,app,actor,name);
        else if(c.letterId()!=null){
            file=c.letterId();
            check(!db.queryForList("""
                SELECT f.id FROM files f JOIN offer_letters l ON l.file_id=f.id JOIN offers o ON o.letter_id=f.id
                WHERE f.id=? AND l.application_id=? AND f.owner_id=l.uploader AND o.state='DRAFT'
                  AND f.purpose='OFFER' AND f.state='READY' AND f.deleted_at IS NULL FOR SHARE OF f
                """,file,app).isEmpty());
        }
        UUID draft=db.queryForObject("""
            INSERT INTO offers(application_id,job_id,jd_id,version_no,state,position,location,compensation,conditions,start_date,expires_at,letter_id)
            SELECT id,job_id,?,(SELECT coalesce(max(version_no),0)+1 FROM offers WHERE application_id=a.id),
                 'DRAFT',?,?,?,?,?,?,? FROM applications a WHERE id=?
            ON CONFLICT(application_id) WHERE state IN ('DRAFT','SENT','ACCEPTED') DO UPDATE
            SET jd_id=excluded.jd_id,position=excluded.position,location=excluded.location,compensation=excluded.compensation,
                conditions=excluded.conditions,start_date=excluded.start_date,expires_at=excluded.expires_at,letter_id=excluded.letter_id
            WHERE offers.state='DRAFT' RETURNING id
            """,UUID.class,c.effectiveJobVersionId(),text(t.position(),200),text(t.location(),300),text(t.compensation(),500),
            text(t.conditions(),4000),java.sql.Date.valueOf(t.startDate()),Timestamp.from(c.expiresAt()),file,app);
        if(send)check(db.update("""
            UPDATE offers SET state='SENT',sender=?,sent_at=statement_timestamp()
            WHERE id=? AND state='DRAFT' AND expires_at>statement_timestamp()
            """,actor,draft)==1);
        return draft;
    }

    private Change expireOffer(Offer offer){
        check(db.update("""
            UPDATE offers SET state='EXPIRED',responded_at=statement_timestamp()
            WHERE id=? AND state='SENT' AND expires_at<=statement_timestamp()
            """,offer.id)==1);
        return new Change("OfferExpired","OFFER_REVIEW","Đề nghị đã hết hạn. Hai bên có thể xem xét bước tiếp theo.",offer.id,true);
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public Change decide(UUID app,String phase,UUID actor,String role,String action,UUID target,Decision c) {
        boolean candidate="CANDIDATE".equals(role);
        Offer offer=latest(app);
        check(offer!=null);
        if(!action.equals("respondCancellation"))check(offer.id.equals(target) && Objects.equals(c.expectedOfferRev(),offer.rev));
        if(action.equals("respondOffer") || action.equals("revokeOffer")){
            boolean revoke=action.equals("revokeOffer");
            allowed(revoke!=candidate);
            check(phase.equals("OFFERED") && offer.state.equals("SENT"));
            valid(revoke || "ACCEPT".equals(c.decision()) || "DECLINE".equals(c.decision()),"Hãy chọn nhận lời hoặc từ chối.");
            boolean accept=!revoke && "ACCEPT".equals(c.decision());
            String reason=revoke?text(c.reason(),1000):!accept && c.reason()!=null && !c.reason().isBlank()?text(c.reason(),1000):null;
            if(db.update("""
                UPDATE offers SET state=?,reason=?,responded_at=statement_timestamp()
                WHERE id=? AND state='SENT' AND expires_at>statement_timestamp()
                """,revoke?"REVOKED":accept?"ACCEPTED":"DECLINED",reason,offer.id)==0)return expireOffer(offer);
            if(revoke)return new Change("OfferRevoked","OFFER_REVIEW","Công ty đã thu hồi đề nghị",offer.id,false);
            return accept?new Change("OfferAccepted","OFFER_ACCEPTED","Ứng viên đã nhận lời, chờ công ty xác nhận tuyển",offer.id,false)
                :new Change("OfferDeclined","OFFER_DECLINED","Ứng viên đã từ chối đề nghị",offer.id,false);
        }
        check(phase.equals("OFFER_ACCEPTED") && offer.state.equals("ACCEPTED"));
        var pending=current(app);
        if(action.equals("confirmHire")){
            allowed(!candidate);
            check(pending==null);
            return new Change("HireConfirmed","HIRED","Công ty đã xác nhận tuyển dụng",offer.id,false);
        }
        if(action.equals("cancelAfterAcceptance")){
            check(pending==null);
            UUID request=db.queryForObject("""
                INSERT INTO offer_cancellations(application_id,offer_id,creator,proposer,reason)
                VALUES (?,?,?,?,?) RETURNING id
                """,UUID.class,app,offer.id,actor,role,text(c.reason(),1000));
            return new Change("CancellationRequested",null,"Có yêu cầu hủy sau nhận lời. Tạm dừng xác nhận tuyển.",request,false);
        }
        check(action.equals("respondCancellation") && pending!=null && pending.id.equals(target)
            && Objects.equals(c.expectedRequestRev(),pending.rev));
        boolean withdraw="WITHDRAW".equals(c.decision());
        boolean dispute="DISPUTE".equals(c.decision());
        valid(withdraw || dispute || "CONFIRM".equals(c.decision()),"Kiểm tra lựa chọn phản hồi.");
        allowed(withdraw==pending.proposer.equals(role));
        if(withdraw)allowed(Boolean.TRUE.equals(db.queryForObject("SELECT creator=? FROM offer_cancellations WHERE id=?",Boolean.class,actor,target)));
        if(pending.state.equals("UNDER_REVIEW")){
            check(withdraw);
            check(db.update("""
                UPDATE offer_cases SET withdrawal_requested_at=clock_timestamp()
                WHERE request_id=? AND withdrawal_requested_at IS NULL
                """,target)==1);
            db.update("UPDATE offer_cancellations SET rev=rev+1 WHERE id=?",target);
            return new Change("CancellationWithdrawalRequested",null,"Đã đề nghị hỗ trợ xác minh việc rút yêu cầu hủy",target,false);
        }
        if(!Instant.now().isBefore(pending.due))return escalate(pending,"TIMEOUT",null);
        if(dispute)return escalate(pending,"DISPUTE",text(c.reason(),1000));
        db.update("UPDATE offer_cancellations SET state=?,rev=rev+1 WHERE id=?",withdraw?"WITHDRAWN":"CONFIRMED",target);
        return withdraw?new Change("CancellationWithdrawn",null,"Đã rút yêu cầu hủy, giữ nguyên thỏa thuận",target,false)
            :new Change("CancellationConfirmed","CANCELLED_AFTER_ACCEPTANCE","Hai bên đã xác nhận hủy sau nhận lời",target,false);
    }

    private Change escalate(Cancellation request,String cause,String reply) {
        db.update("UPDATE offer_cancellations SET state='UNDER_REVIEW',reply=?,rev=rev+1 WHERE id=?",reply,request.id);
        db.update("INSERT INTO offer_cases(request_id,cause) VALUES (?,?)",request.id,cause);
        return new Change("CancellationEscalated",null,"Yêu cầu hủy đã chuyển sang hỗ trợ xác minh",request.id,cause.equals("TIMEOUT"));
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public Change expire(UUID app){
        var offer=latest(app);
        if(offer==null)return null;
        if(offer.state.equals("SENT") && !offer.expires.isAfter(Instant.now()))return expireOffer(offer);
        var request=current(app);
        if(request!=null && request.state.equals("PENDING") && !request.due.isAfter(Instant.now()))
            return escalate(request,"TIMEOUT",null);
        return null;
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public Change resolve(UUID app,UUID actor,UUID request,Finding c) {
        var offer=latest(app);
        var pending=current(app);
        check(offer!=null && offer.state.equals("ACCEPTED") && pending!=null && pending.id.equals(request)
            && pending.state.equals("UNDER_REVIEW") && Objects.equals(c.expectedRequestRev(),pending.rev));
        String resolution=text(c.resolution(),12);
        valid(Set.of("CANCEL","KEEP","WITHDRAW").contains(resolution),"Kiểm tra kết luận.");
        check(db.update("""
            UPDATE offer_cases SET reviewer=?,finding=?,candidate_view=?,company_view=?,resolved_at=clock_timestamp()
            WHERE request_id=? AND resolved_at IS NULL AND (?<>'WITHDRAW' OR withdrawal_requested_at IS NOT NULL)
            """,actor,text(c.finding(),2000),text(c.candidateView(),1000),text(c.companyView(),1000),request,resolution)==1);
        db.update("UPDATE offer_cancellations SET state='RESOLVED',resolution=?,rev=rev+1 WHERE id=?",resolution,request);
        boolean cancel=resolution.equals("CANCEL");
        return new Change("CancellationResolved",cancel?"CANCELLED_AFTER_ACCEPTANCE":null,
            cancel?"Đã xác minh và hủy sau nhận lời":"Đã xác minh và giữ nguyên thỏa thuận",request,false);
    }

    public List<Map<String,Object>> history(UUID app,boolean candidate){
        return db.queryForList("""
            SELECT o.id,o.state,o.version_no,o.rev,o.position,o.location,o.compensation,o.conditions,
                o.start_date::text AS start_date,o.expires_at,o.sent_at,o.responded_at,o.reason,o.jd_id,j.version_no AS jd_number,
                o.letter_id,l.name AS letter_name
            FROM offers o JOIN job_versions j ON j.id=o.jd_id LEFT JOIN offer_letters l ON l.file_id=o.letter_id
            WHERE o.application_id=? AND (NOT ? OR o.state<>'DRAFT') ORDER BY o.version_no DESC
            """,app,candidate);
    }
    public List<Map<String,Object>> requests(UUID app,UUID actor){
        return db.queryForList("""
            SELECT c.id,c.state,c.proposer,c.creator=? AS mine,c.reason,c.reply,c.due_at,c.rev,c.resolution,
                t.withdrawal_requested_at FROM offer_cancellations c LEFT JOIN offer_cases t ON t.request_id=c.id
            WHERE c.application_id=? ORDER BY c.created_at DESC
            """,actor,app);
    }
}
