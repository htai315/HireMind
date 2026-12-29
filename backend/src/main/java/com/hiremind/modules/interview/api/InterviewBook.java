package com.hiremind.modules.interview.api;

import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.http.HttpStatus.*;

@Service
public class InterviewBook {
    private final JdbcTemplate db;
    private final ObjectMapper mapper=new ObjectMapper();

    public InterviewBook(JdbcTemplate db) {this.db=db;}

    public record Criterion(String name,String question,String note) {}
    public record Command(Long expectedRev,String action,UUID slot,UUID request,Instant start,String zone,
                          Integer minutes,String topic,String mode,String place,String reason,Instant due,
                          String feedback,List<Criterion> criteria) {}
    public record Transition(String event,String state,String message) {}
    private record Slot(UUID id,String previous,String status,Instant start,int minutes,boolean candidateOk,boolean recruiterOk,Instant deadline) {}
    private record Proposal(UUID id,String proposer,Instant start,String zone,Instant due) {}

    private static void check(boolean ok) {
        if(!ok) throw new ResponseStatusException(CONFLICT,"Lịch đã thay đổi hoặc hết hạn. Hãy mở lịch mới nhất.");
    }
    private static void validate(boolean ok,String hint) {
        if(!ok)throw new ResponseStatusException(UNPROCESSABLE_CONTENT,hint);
    }
    private static String field(String s,int max) {
        validate(s!=null && !s.isBlank() && s.length()<=max && s.indexOf(0)<0,"Kiểm tra nội dung và độ dài thông tin phỏng vấn.");
        return s.strip();
    }
    private static void time(Command c,Instant now) {
        validate(c.start()!=null && c.start().isAfter(now) && c.start().isBefore(Instant.parse("+10000-01-01T00:00:00Z")),
            "Chọn thời điểm phỏng vấn trong tương lai.");
        validate(c.zone()!=null && ZoneId.getAvailableZoneIds().contains(c.zone()),"Kiểm tra múi giờ đã chọn.");
    }
    private static void allowed(boolean ok) {
        if(!ok)throw new ResponseStatusException(FORBIDDEN,"Vai trò này không thể thực hiện thao tác.");
    }
    private Slot active(UUID app) {
        return db.query("""
            SELECT id,previous_state,status,starts_at,minutes,candidate_ok,recruiter_ok,
               CASE WHEN status='PENDING_CONFIRMATION' THEN coalesce(reply_by,starts_at) ELSE starts_at END
            FROM interview_slots WHERE application_id=? AND active FOR UPDATE
            """,(r,n)->new Slot(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getTimestamp(4).toInstant(),
                r.getInt(5),r.getBoolean(6),r.getBoolean(7),r.getTimestamp(8).toInstant()),app).stream().findFirst().orElse(null);
    }
    private Proposal pending(UUID slot) {
        return db.query("""
            SELECT id,proposer,proposed_at,zone,due_at FROM reschedule_requests
            WHERE slot_id=? AND status='PENDING'
            """,(r,n)->new Proposal(r.getObject(1,UUID.class),r.getString(2),r.getTimestamp(3).toInstant(),
                r.getString(4),r.getTimestamp(5).toInstant()),slot).stream().findFirst().orElse(null);
    }

    // Application owns the row lock, rev check, authorization and event publication.
    @Transactional(propagation=Propagation.MANDATORY)
    public Transition change(UUID app,String state,UUID actor,String role,Command c) {
        boolean candidate=role.equals("CANDIDATE");
        allowed(candidate || role.equals("RECRUITER"));
        var s=active(app);
        var now=Instant.now();
        String action=field(c.action(),30);
        if(action.equals("INVITE")){
            allowed(!candidate);
            check(s==null && Set.of("SHORTLISTED","INTERVIEWED").contains(state));
            time(c,now);
            Instant deadline=c.due()==null?c.start():c.due();
            validate(deadline.isAfter(now) && !deadline.isAfter(c.start()),"Hạn trả lời cần ở tương lai và không sau giờ gặp.");
            validate(c.minutes()!=null && c.minutes()>0 && c.minutes()<=1440,"Thời lượng từ 1 đến 1.440 phút.");
            validate("ONLINE".equals(c.mode()) || "ONSITE".equals(c.mode()),"Chọn hình thức phỏng vấn.");
            String place=field(c.place(),1000);
            if(c.mode().equals("ONLINE")){
                java.net.URI url;
                try {url=java.net.URI.create(place);}
                catch(IllegalArgumentException ex){throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Kiểm tra liên kết phòng họp.");}
                validate("https".equalsIgnoreCase(url.getScheme()) && url.getHost()!=null && url.getRawUserInfo()==null,
                    "Hãy dùng liên kết phòng họp HTTPS.");
            }
            db.update("""
                INSERT INTO interview_slots(application_id,job_id,jd_id,round_no,version_no,previous_state,
                    topic,mode,place,starts_at,zone,minutes,reply_by,status)
                SELECT id,job_id,effective_jd(id),
                    (SELECT coalesce(max(round_no),0)+1 FROM interview_slots WHERE application_id=a.id),1,state,
                    ?,?,?,?,?,?,?,'PENDING_CONFIRMATION' FROM applications a WHERE id=?
                """,field(c.topic(),120),c.mode(),place,Timestamp.from(c.start()),c.zone(),c.minutes(),Timestamp.from(deadline),app);
            return new Transition("InterviewInvited","INTERVIEW_SCHEDULED","Đã gửi lời mời phỏng vấn");
        }
        check(state.equals("INTERVIEW_SCHEDULED") && s!=null && s.id.equals(c.slot()));
        boolean future=now.isBefore(s.deadline);
        boolean confirmed=s.status.equals("CONFIRMED");
        switch(action) {
            case "CONFIRM" -> {
                check(future && (s.status.equals("PENDING_CONFIRMATION") || s.status.equals("RECONFIRM")));
                check(candidate?!s.candidateOk:!s.recruiterOk);
                boolean both=candidate?s.recruiterOk:s.candidateOk;
                db.update("UPDATE interview_slots SET candidate_ok=?,recruiter_ok=? WHERE id=?",
                    candidate||s.candidateOk,!candidate||s.recruiterOk,s.id);
                if(both) confirm(s.id);
                return new Transition("InterviewConfirmed",null,both?"Đã xác nhận lịch phỏng vấn":"Đã xác nhận lại, đang chờ bên còn lại");
            }
            case "REQUEST_CHANGE" -> {
                check(confirmed && future);
                time(c,now);
                validate(!c.start().equals(s.start),"Hãy chọn giờ khác với lịch ban đầu.");
                Instant due=s.start.isBefore(c.start())?s.start:c.start();
                if(c.due()!=null && c.due().isBefore(due)) due=c.due();
                validate(due.isAfter(now),"Hạn phản hồi phải ở tương lai.");
                db.update("""
                    INSERT INTO reschedule_requests(slot_id,actor_id,proposer,proposed_at,zone,reason,due_at)
                    VALUES (?,?,?,?,?,?,?)
                    """,s.id,actor,role,Timestamp.from(c.start()),c.zone(),field(c.reason(),500),Timestamp.from(due));
                stop(s.id,"RESCHEDULE_REQUESTED");
                return new Transition("InterviewChangeRequested",null,"Đang chờ phản hồi đề nghị đổi giờ");
            }
            case "ACCEPT_CHANGE","DECLINE_CHANGE" -> {
                Proposal p=pending(s.id);
                check(p!=null && p.id.equals(c.request()) && s.status.equals("RESCHEDULE_REQUESTED"));
                allowed(!p.proposer.equals(role));
                if(!now.isBefore(p.due))return lapse(s,p,now);
                boolean accept=action.equals("ACCEPT_CHANGE");
                resolve(p,accept?"ACCEPTED":"DECLINED");
                if(!accept)return reconfirm(s);
                stop(s.id,"SUPERSEDED");
                UUID replacement=db.queryForObject("""
                    INSERT INTO interview_slots(application_id,job_id,jd_id,round_no,version_no,previous_state,topic,
                        mode,place,starts_at,zone,minutes,status,candidate_ok,recruiter_ok,confirmed_at)
                    SELECT application_id,job_id,jd_id,round_no,version_no+1,previous_state,topic,mode,place,?,?,minutes,
                        'CONFIRMED',true,true,clock_timestamp() FROM interview_slots WHERE id=? RETURNING id
                    """,UUID.class,Timestamp.from(p.start),p.zone,s.id);
                confirm(replacement);
                return new Transition("InterviewChanged",null,"Hai bên đã đồng ý giờ phỏng vấn mới");
            }
            case "DECLINE","CANCEL" -> {
                boolean decline=action.equals("DECLINE");
                allowed(candidate==decline);
                check(future && (!decline || s.status.equals("PENDING_CONFIRMATION")));
                var p=pending(s.id);
                if(p!=null)resolve(p,"CANCELLED");
                stop(s.id,decline?"DECLINED":"CANCELLED");
                return new Transition(decline?"InterviewDeclined":"InterviewCancelled",s.previous,
                    decline?"Đã từ chối lời mời phỏng vấn":"Nhà tuyển dụng đã hủy buổi phỏng vấn");
            }
            case "COMPLETE","NO_SHOW" -> {
                allowed(!candidate);
                check(confirmed && !now.isBefore(s.start.plusSeconds(s.minutes*60L)));
                boolean met=action.equals("COMPLETE");
                stop(s.id,met?"COMPLETED":"NO_SHOW");
                String note=met && (c.reason()==null || c.reason().isBlank())?null:field(c.reason(),2000);
                String feedback=met && c.feedback()!=null && !c.feedback().isBlank()?field(c.feedback(),1500):null;
                var rows=c.criteria()==null?List.<Criterion>of():c.criteria();
                validate(rows.size()<=20,"Tối đa 20 tiêu chí.");
                for(var row:rows) {
                    validate(row!=null,"Kiểm tra tiêu chí.");
                    field(row.name(),100);field(row.question(),500);field(row.note(),1000);
                }
                db.update("UPDATE interview_slots SET private_note=?,published_feedback=?,assessment=?::jsonb WHERE id=?",
                    note,feedback,met?mapper.writeValueAsString(rows):null,s.id);
                return new Transition(met?"InterviewCompleted":"InterviewNoShow",met?"INTERVIEWED":s.previous,
                    met?"Đã hoàn thành vòng phỏng vấn":"Nhà tuyển dụng ghi nhận vắng mặt");
            }
            default -> throw new ResponseStatusException(BAD_REQUEST,"Thao tác lịch không hợp lệ.");
        }
    }

    private void stop(UUID slot,String status) {
        db.update("DELETE FROM interview_reminders WHERE slot_id=?",slot);
        db.update("UPDATE interview_slots SET status=? WHERE id=?",status,slot);
    }
    private void confirm(UUID slot) {
        db.update("UPDATE interview_slots SET status='CONFIRMED',confirmed_at=clock_timestamp() WHERE id=?",slot);
        db.update("""
            INSERT INTO interview_reminders(slot_id,hours_before,due_at)
            SELECT id,h,starts_at-h*interval '1 hour' FROM interview_slots CROSS JOIN (VALUES (1),(24)) offsets(h)
            WHERE id=? AND starts_at-h*interval '1 hour'>confirmed_at
            """,slot);
    }
    private void resolve(Proposal p,String status) {
        db.update("UPDATE reschedule_requests SET status=?,resolved_at=clock_timestamp() WHERE id=?",status,p.id);
    }
    private Transition reconfirm(Slot s) {
        db.update("UPDATE interview_slots SET status='RECONFIRM',candidate_ok=false,recruiter_ok=false WHERE id=?",s.id);
        return new Transition("InterviewReconfirmationRequired",null,"Cần cả hai bên xác nhận lại giờ gốc");
    }
    private Transition lapse(Slot s,Proposal p,Instant now) {
        if(p!=null)resolve(p,"EXPIRED");
        if(p!=null && s.start.isAfter(now))return reconfirm(s);
        stop(s.id,"EXPIRED");
        return new Transition("InterviewExpired",s.previous,"Lịch chưa được xác nhận đã hết hạn. Cần hẹn mới.");
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public Transition expire(UUID app) {
        var s=active(app);
        if(s==null || s.status.equals("CONFIRMED"))return null;
        var p=pending(s.id);
        Instant now=Instant.now();
        return now.isBefore(p==null?s.deadline:p.due)?null:lapse(s,p,now);
    }

    public record Reminders(Boolean day,Boolean hour) {}
    public Reminders preferences(UUID user) {
        return db.query("SELECT day_before,hour_before FROM interview_reminder_preferences WHERE user_id=?",
            (r,n)->new Reminders(r.getBoolean(1),r.getBoolean(2)),user).stream().findFirst().orElse(new Reminders(true,true));
    }
    public void preferences(UUID user,Reminders input) {
        validate(input.day()!=null && input.hour()!=null,"Hãy chọn các mốc nhắc lịch.");
        db.update("""
            INSERT INTO interview_reminder_preferences(user_id,day_before,hour_before) VALUES (?,?,?)
            ON CONFLICT(user_id) DO UPDATE SET day_before=excluded.day_before,hour_before=excluded.hour_before
            """,user,input.day(),input.hour());
    }

    // Scope overlap checks to the current viewer. Never disclose the other meeting.
    public List<Map<String,Object>> history(UUID app,UUID user,boolean candidate) {
        String owner=candidate?"applicant":"recruiter";
        String privateFields=candidate?"":",s.private_note,s.assessment::text AS criteria";
        return db.queryForList("""
            SELECT s.id,s.round_no,s.version_no,s.status,s.active,s.starts_at,s.zone,s.minutes,s.mode,s.topic,
                d.version_no AS jd_number,s.candidate_ok,s.recruiter_ok,s.published_feedback,s.reply_by,
                CASE WHEN s.active AND a.recruiter IS NOT NULL THEN s.place END AS place,
                p.id AS request_id,p.proposed_at,p.zone AS proposed_zone,p.reason,p.proposer,p.due_at,
                (SELECT min(hours_before) FROM current_interview_reminders
                    WHERE slot_id=s.id AND coalesce(CASE WHEN hours_before=1 THEN pref.hour_before ELSE pref.day_before END,true)) AS reminder,
                EXISTS(SELECT FROM interview_slots o JOIN readable_submissions x ON x.id=o.application_id
                    WHERE x.%1$s=? AND x.recruiter IS NOT NULL AND o.active AND o.id<>s.id
                    AND o.starts_at<coalesce(p.proposed_at,s.starts_at)+s.minutes*interval '1 minute'
                    AND o.starts_at+o.minutes*interval '1 minute'>coalesce(p.proposed_at,s.starts_at)) AS overlap
                %2$s
            FROM interview_slots s JOIN readable_submissions a ON a.id=s.application_id
            LEFT JOIN interview_reminder_preferences pref ON pref.user_id=a.%1$s
            JOIN job_versions d ON d.id=s.jd_id
            LEFT JOIN reschedule_requests p ON p.slot_id=s.id AND p.status='PENDING'
            WHERE a.%1$s=? AND a.id=? ORDER BY s.round_no DESC,s.version_no DESC
            """.formatted(owner,privateFields),user,user,app);
    }

    public List<Map<String,Object>> calendar(UUID user,boolean candidate,Instant from,Instant to) {
        return db.queryForList("""
            SELECT s.id,s.application_id,s.starts_at,s.zone,s.minutes,s.topic,s.status,s.round_no,a.company,a.title,
                (SELECT min(hours_before) FROM current_interview_reminders
                    WHERE slot_id=s.id AND coalesce(CASE WHEN hours_before=1 THEN pref.hour_before ELSE pref.day_before END,true)) AS reminder
            FROM interview_slots s JOIN readable_submissions a ON a.id=s.application_id
            LEFT JOIN interview_reminder_preferences pref ON pref.user_id=a.%1$s
            WHERE a.%1$s=? AND a.recruiter IS NOT NULL AND s.active AND s.starts_at>=? AND s.starts_at<?
            ORDER BY s.starts_at,s.id
            """.formatted(candidate?"applicant":"recruiter"),user,Timestamp.from(from),Timestamp.from(to));
    }
}
