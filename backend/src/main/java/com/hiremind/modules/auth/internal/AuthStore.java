package com.hiremind.modules.auth.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.hiremind.modules.auth.internal.AuthPolicy.*;

@Service
@Profile("!worker")
class AuthStore {
    record Account(UUID id, String email, String displayName, String activeRole, List<String> roles) {}
    record Local(UUID user, String hash, long rev) {}
    private final JdbcTemplate db;

    AuthStore(JdbcTemplate db) { this.db = db; }

    // Serialise credential, grant and session changes on the same parent, then recheck eligibility.
    private void lock(UUID user) {
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE", UUID.class, user);
    }

    Local local(String email) {
        return db.query("""
            SELECT u.id, a.password_hash, a.rev FROM users u JOIN auth_identities a ON a.user_id=u.id
            WHERE u.email=? AND u.state='ACTIVE' AND u.email_verified_at IS NOT NULL AND a.provider='LOCAL'
            """, (r,i)->new Local(r.getObject(1,UUID.class),r.getString(2),r.getLong(3)), email)
            .stream().findFirst().orElse(null);
    }

    @Transactional
    public String request(String email, String purpose) {
        boolean signup = purpose.equals("SIGNUP");
        if (signup) db.update("""
            INSERT INTO users(email,display_name) VALUES (?, 'Chờ xác minh') ON CONFLICT(email) DO NOTHING
            """,email);
        var ids = db.queryForList("SELECT id FROM users WHERE email=? AND state=? FOR UPDATE",
            UUID.class,email,signup ? "UNVERIFIED" : "ACTIVE");
        if (ids.isEmpty() || (!signup && local(email)==null)) return null;
        UUID user = ids.get(0);
        String secret = token();
        db.update("""
            INSERT INTO verification_tokens(user_id,purpose,target_email,token_hash,expires_at)
            VALUES (?,?,?,?,now()+interval '15 minutes')
            """, user,purpose,email,hash(secret));
        return secret;
    }

    @Transactional
    public void finish(String purpose, String secret, String encoded, String name, String role) {
        var users = db.queryForList("""
            SELECT user_id FROM verification_tokens WHERE purpose=? AND token_hash=? AND consumed_at IS NULL
            """, UUID.class,purpose,hash(secret));
        if (users.isEmpty()) throw invalidToken();
        UUID id = users.get(0);
        lock(id);
        int used = db.update("""
            UPDATE verification_tokens t SET consumed_at=clock_timestamp(), rev=t.rev+1 FROM users u
            WHERE t.user_id=u.id AND u.id=? AND t.target_email=u.email AND t.purpose=?
              AND t.token_hash=? AND t.consumed_at IS NULL AND t.expires_at>clock_timestamp() AND u.state=?
            """,id,purpose,hash(secret),purpose.equals("SIGNUP") ? "UNVERIFIED" : "ACTIVE");
        if (used!=1) throw invalidToken();
        db.update("""
            UPDATE verification_tokens SET consumed_at=now(),rev=rev+1
            WHERE user_id=? AND purpose=? AND consumed_at IS NULL
            """,id,purpose);
        if (purpose.equals("SIGNUP")) {
            db.update("""
                UPDATE users SET display_name=?,state='ACTIVE',email_verified_at=now(),rev=rev+1 WHERE id=?
                """, name,id);
            db.update("""
                INSERT INTO auth_identities(user_id,provider,subject,password_hash,linked_at)
                VALUES (?,'LOCAL',?,?,now())
                """,id,id.toString(),encoded);
            grant(id,role);
        } else {
            if (db.update("""
                UPDATE auth_identities SET password_hash=?,rev=rev+1 WHERE user_id=? AND provider='LOCAL'
                """,encoded,id)!=1) throw invalidToken();
            db.update("UPDATE sessions SET revoked_at=now(),rev=rev+1 WHERE user_id=? AND revoked_at IS NULL",id);
        }
    }

    @Transactional
    public void enrollRecruiter(String secret) {
        UUID id = account(secret).id();
        lock(id);
        if (!account(secret).activeRole().equals("CANDIDATE") || db.queryForObject("""
                SELECT EXISTS(SELECT FROM user_roles g JOIN roles r ON r.id=g.role_id
                    WHERE g.user_id=? AND r.code='RECRUITER')
                """, Boolean.class,id))
            throw new Failure(403,"ROLE","Không thể đăng ký lại tư cách tuyển dụng.");
        grant(id,"RECRUITER");
    }

    private void grant(UUID id,String role) {
        if (db.update("""
            INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code=?
            """,id,publicRole(role))!=1) throw new IllegalStateException("Role catalogue missing");
    }

    private List<String> roles(UUID id) {
        return db.queryForList("""
            SELECT r.code FROM user_roles g JOIN roles r ON r.id=g.role_id
            WHERE g.user_id=? AND g.revoked_at IS NULL ORDER BY (r.code='ADMIN'),r.code
            """,String.class,id);
    }

    private String issue(UUID id, String previous) {
        var roles = roles(id);
        if (roles.isEmpty()) throw expired();
        logout(previous);
        String secret = token();
        db.update("""
            INSERT INTO sessions(user_id,token_hash,active_role_id,expires_at)
            SELECT ?,?,id,now()+make_interval(secs=>?) FROM roles WHERE code=?
            """,id,hash(secret),SESSION_LIFE.toSeconds(),roles.get(0));
        return secret;
    }

    @Transactional
    public String login(Local verified, String email, String previous) {
        lock(verified.user());
        if (!verified.equals(local(email))) throw expired();
        return issue(verified.user(),previous);
    }

    Account account(String secret) {
        if (secret == null || secret.isEmpty()) throw expired();
        var row = db.query("""
            SELECT u.id,u.email,u.display_name,r.code FROM sessions s
            JOIN users u ON u.id=s.user_id JOIN roles r ON r.id=s.active_role_id
            WHERE s.token_hash=? AND s.revoked_at IS NULL AND s.expires_at>clock_timestamp()
              AND u.state='ACTIVE' AND u.email_verified_at IS NOT NULL
            """,(r,i)->new Account(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(4),List.of()),
            hash(secret)).stream().findFirst().orElseThrow(AuthPolicy::expired);
        var roles = roles(row.id());
        if (!roles.contains(row.activeRole())) throw expired();
        return new Account(row.id(),row.email(),row.displayName(),row.activeRole(),roles);
    }

    void logout(String secret) {
        if (secret!=null && !secret.isBlank())
            db.update("UPDATE sessions SET revoked_at=now(),rev=rev+1 WHERE token_hash=? AND revoked_at IS NULL",hash(secret));
    }

    @Transactional
    public String switchRole(String previous, String role) {
        UUID id = account(previous).id();
        lock(id);
        var current = account(previous);
        if (role==null || !current.roles().contains(role)) throw new Failure(403,"ROLE","Bạn chưa được cấp vai trò này.");
        String secret = token();
        if (db.update("""
            UPDATE sessions SET token_hash=?,active_role_id=(SELECT id FROM roles WHERE code=?),rev=rev+1
            WHERE user_id=? AND token_hash=? AND revoked_at IS NULL AND expires_at>clock_timestamp()
            """,hash(secret),role,id,hash(previous))!=1) throw expired();
        return secret;
    }

    @Transactional
    public String google(GoogleLogin.Identity identity, String role, String previous, boolean link) {
        var bound = db.queryForList("""
            SELECT user_id FROM auth_identities WHERE provider='GOOGLE' AND subject=?
            """, UUID.class,identity.subject());
        UUID id;
        if (link) {
            id = account(previous).id();
            lock(id);
            if (!account(previous).email().equals(identity.email()) || !bound.isEmpty())
                throw new Failure(409,"LINK","Không thể liên kết danh tính này.");
        } else if (!bound.isEmpty()) {
            id=bound.get(0);
            lock(id);
            if (!Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM users u JOIN auth_identities a ON u.id=a.user_id
                WHERE u.id=? AND u.state='ACTIVE' AND u.email_verified_at IS NOT NULL
                  AND a.provider='GOOGLE' AND a.subject=?)
                """,Boolean.class,id,identity.subject()))) throw expired();
            return issue(id,previous);
        } else {
            var created = db.queryForList("""
                INSERT INTO users(email,display_name,email_verified_at,state) VALUES (?,?,now(),'ACTIVE')
                ON CONFLICT(email) DO NOTHING RETURNING id
                """,UUID.class,identity.email(),identity.name());
            if (created.isEmpty()) throw new Failure(409,"EXISTING","Cần đăng nhập tài khoản hiện có trước khi liên kết.");
            id=created.get(0);
            grant(id,role);
        }
        db.update("INSERT INTO auth_identities(user_id,provider,subject,linked_at) VALUES (?,'GOOGLE',?,now())",
            id,identity.subject());
        return issue(id,previous);
    }
}
