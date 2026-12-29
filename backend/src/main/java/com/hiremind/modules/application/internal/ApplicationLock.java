package com.hiremind.modules.application.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static com.hiremind.modules.application.internal.SubmissionService.require;

@Component
@Profile("!worker")
class ApplicationLock {
    private final WorkIdentity identity;
    private final JdbcTemplate db;
    ApplicationLock(WorkIdentity identity,JdbcTemplate db){this.identity=identity;this.db=db;}
    private static void eligible(boolean ok) {
        if(!ok)throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy đơn hoặc bạn không còn quyền xử lý.");
    }
    String lock(String secret,Actor a,UUID id,Long rev,boolean withdrawing) {
        // Keep company, assignment and posting stable through the decision. Withdrawal
        // remains possible when the company or posting has been restricted.
        boolean candidate=a.role().equals("CANDIDATE");
        String scope=candidate?"applicant":"recruiter";
        var rows=db.queryForList("SELECT job_id FROM readable_submissions WHERE id=? AND "+scope+"=?",UUID.class,id,a.id());
        eligible(!rows.isEmpty());
        UUID job=rows.get(0);
        if(!withdrawing) {
            eligible(!db.queryForList("""
                SELECT rc.member_id FROM recruiting_companies rc JOIN jobs j ON j.owner_member_id=rc.member_id
                WHERE j.id=? FOR SHARE OF rc
                """,job).isEmpty());
            db.queryForList("SELECT id FROM jobs WHERE id=? FOR SHARE",job);
        }
        var row=db.queryForMap("SELECT state,rev,closed_at FROM applications WHERE id=? FOR UPDATE",id);
        eligible(identity.actor(secret).equals(a));
        eligible(!db.queryForList("SELECT id FROM readable_submissions WHERE id=? AND "+scope+"=?"+
            (withdrawing?"":" AND recruiter IS NOT NULL"),id,a.id()).isEmpty());
        require(row.get("closed_at")==null && row.get("rev").equals(rev),"Đơn đã thay đổi. Hãy tải lại trước khi tiếp tục.");
        return (String)row.get("state");
    }

}
