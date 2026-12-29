package com.hiremind.modules.candidate.api;

import com.hiremind.modules.auth.api.WorkIdentity;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("!worker")
public class CandidateAccess {
    private final JdbcTemplate db;
    private final WorkIdentity identity;
    public CandidateAccess(JdbcTemplate db,WorkIdentity identity) { this.db=db; this.identity=identity; }

    public UUID user(String session) {
        var actor=identity.actor(session);
        if (!"CANDIDATE".equals(actor.role()))
            throw new ResponseStatusException(FORBIDDEN,"Hãy chuyển sang không gian ứng viên.");
        return actor.id();
    }

    public UUID find(UUID user) {
        return db.queryForList("SELECT id FROM candidates WHERE user_id=?",UUID.class,user)
            .stream().findFirst().orElse(null);
    }

    public UUID lock(UUID user) {
        db.update("INSERT INTO candidates(user_id) VALUES (?) ON CONFLICT DO NOTHING",user);
        return db.queryForObject("SELECT id FROM candidates WHERE user_id=? FOR UPDATE",UUID.class,user);
    }

    public static void require(boolean allowed) {
        if (!allowed) throw new ResponseStatusException(CONFLICT,"Dữ liệu đã thay đổi. Hãy tải lại trang.");
    }

    public static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND,"Không tìm thấy dữ liệu trong hồ sơ của bạn.");
    }

    public static String field(String input,int limit) {
        if (input==null || input.isBlank() || input.length()>limit || input.indexOf(0)>=0)
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Kiểm tra trường bắt buộc và độ dài nội dung.");
        return input.strip();
    }

    public static String optional(String input,int limit) {
        return input==null || input.isBlank()?null:field(input,limit);
    }
}
