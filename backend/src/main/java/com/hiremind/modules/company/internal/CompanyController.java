package com.hiremind.modules.company.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import com.hiremind.modules.moderation.api.CompanyReview;
import com.hiremind.modules.recruiter.api.Assignments;
import com.hiremind.modules.storage.api.VerificationFiles;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static com.hiremind.modules.recruiter.api.Assignments.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/company")
@Transactional
class CompanyController {
    private final JdbcTemplate db;
    private final WorkIdentity identity;
    private final Assignments assignments;
    private final CompanyReview review;
    private final VerificationFiles files;

    CompanyController(JdbcTemplate db,WorkIdentity identity,Assignments assignments,
                      CompanyReview review,VerificationFiles files) {
        this.db=db;
        this.identity=identity;
        this.assignments=assignments;
        this.review=review;
        this.files=files;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",e.getReason()));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<?> duplicate() {
        return ResponseEntity.status(CONFLICT).body(Map.of("message","Thông tin đã được đăng ký. Vui lòng liên hệ hỗ trợ."));
    }

    @ModelAttribute(value="actor",binding=false)
    Actor actor(@CookieValue(value="HM_SESSION",required=false) String secret) {
        return identity.actor(secret);
    }

    @PostMapping("/profile")
    void save(@ModelAttribute("actor") Actor actor,@RequestBody Assignments.Profile input) {
        assignments.save(actor,input);
    }

    record Confirmation(String token) {}
    @PostMapping("/confirm")
    void confirm(@ModelAttribute("actor") Actor actor,@RequestBody Confirmation body) {
        assignments.confirm(actor,body.token());
    }

    @GetMapping
    Map<String,Object> dashboard(@ModelAttribute("actor") Actor actor) {
        boolean admin=actor.role().equals("ADMIN");
        boolean accounts=admin && review.canManageAccounts(actor);
        if (accounts && !review.canReview(actor))
            return Map.of("admin",true,"accounts",true,"profile",Map.of(),"companies",List.of(),
                "history",List.of(),"invitations",List.of());
        if (admin) review.require(actor);
        var profile=admin ? Map.of() : assignments.profile(actor);
        // Only the current assignee sees this company. Previous submissions and
        // identity documents are never inherited by a successor.
        var companies=db.queryForList("""
            SELECT c.id,c.rev,c.name,c.legal_key,c.about,c.website,c.verification,c.operation,
                   m.state AS membership,p.work_email AS representative,
                   v.id AS submission,v.state AS review,v.reason,
                   v.legal_data->>'name' AS proposed_name,v.legal_data->>'key' AS proposed_key,
                   v.legal_data->>'basis' AS basis,v.legal_data->>'contact' AS contact,
                   d.file_id AS document,h.id AS transfer,h.state AS transfer_state,h.reason AS transfer_reason,
                   s.work_email AS successor,hp.basis AS proof_basis,hp.file_id AS proof,
                   EXISTS(SELECT FROM recruiting_companies a WHERE a.company_id=c.id) AS ready
            FROM companies c
            LEFT JOIN memberships m ON c.id=m.company_id AND m.state IN ('ACTIVE','PENDING')
            LEFT JOIN recruiter_profiles p ON m.recruiter_id=p.id
            LEFT JOIN LATERAL (SELECT * FROM company_verifications v WHERE v.company_id=c.id
                AND (? OR v.submitted_by=?) ORDER BY created_at DESC LIMIT 1) v ON true
            LEFT JOIN verification_documents d ON v.id=d.verification_id
            LEFT JOIN handovers h ON h.company_id=c.id AND h.state IN ('PENDING','UNDER_REVIEW')
            LEFT JOIN recruiter_profiles s ON s.id=h.successor_id
            LEFT JOIN handover_proofs hp ON hp.handover_id=h.id AND ?
            WHERE ? OR (p.user_id=? AND p.verified_at IS NOT NULL AND c.operation='ACTIVE')
            ORDER BY (v.state='PENDING' OR h.state='UNDER_REVIEW') DESC NULLS LAST,c.created_at DESC
            """,admin,actor.id(),admin,admin,actor.id());
        var invitations=admin ? List.of() : db.queryForList("""
            SELECT c.name,c.legal_key,h.state FROM handovers h JOIN companies c ON c.id=h.company_id
            WHERE h.successor_id=? AND h.state IN ('PENDING','UNDER_REVIEW')
            """,profile.get("id"));
        var history=admin ? List.of() : db.queryForList("""
            SELECT h.state,h.closed_at::date AS date,(h.successor_id=?::uuid) AS incoming
            FROM handovers h JOIN memberships m ON m.id=h.former_member_id
            WHERE h.closed_at IS NOT NULL AND (m.recruiter_id=? OR h.successor_id=?)
            ORDER BY h.closed_at DESC LIMIT 5
            """,profile.get("id"),profile.get("id"),profile.get("id"));
        return Map.of("admin",admin,"accounts",accounts,"history",history,
            "profile",profile,"companies",companies,"invitations",invitations);
    }

    private String key(String value) {
        String key=field(value,60).replaceAll("[ .-]","").toUpperCase(Locale.ROOT);
        if (!key.matches("[A-Z0-9]{3,40}"))
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Mã đăng ký cần từ 3 đến 40 chữ cái hoặc số.");
        return key;
    }

    private boolean duplicateKey(String key,UUID except) {
        return db.queryForObject("""
            SELECT EXISTS(SELECT FROM companies WHERE legal_key=? AND id IS DISTINCT FROM ?::uuid
              UNION ALL SELECT FROM company_verifications WHERE state='PENDING' AND legal_data->>'key'=?
              AND company_id IS DISTINCT FROM ?::uuid)
            """,Boolean.class,key,except,key,except);
    }

    @GetMapping("/check")
    Map<String,Boolean> available(@ModelAttribute("actor") Actor actor,@RequestParam String code) {
        assignments.verified(actor);
        return Map.of("duplicate",duplicateKey(key(code),null));
    }

    private Map<String,Object> lock(UUID company,Long rev) {
        var rows=db.queryForList("SELECT * FROM companies WHERE id=? AND rev=? FOR UPDATE",company,rev);
        check(rows.size()==1);
        return rows.get(0);
    }

    private void bump(UUID company) {
        db.update("UPDATE companies SET rev=rev+1 WHERE id=?",company);
    }

    @PostMapping("/submit")
    void submit(@ModelAttribute("actor") Actor actor,@RequestParam(required=false) UUID company,
                @RequestParam(required=false) Long rev,@RequestParam String name,@RequestParam String code,
                @RequestParam String contact,@RequestParam String basis,@RequestParam MultipartFile pdf) {
        UUID profile=assignments.verified(actor);
        String proposed=field(name,180);
        String legal=key(code);
        if (duplicateKey(legal,company))
            throw new ResponseStatusException(CONFLICT,"Mã đăng ký đã tồn tại. Liên hệ hỗ trợ để xác minh bàn giao.");
        if (company==null) {
            company=db.queryForObject("""
                INSERT INTO companies(name,legal_key,verification) VALUES (?,?,'PENDING_VERIFICATION') RETURNING id
                """,UUID.class,proposed,legal);
            assignments.register(company,profile);
        } else {
            var current=lock(company,rev);
            assignments.member(actor,company,true);
            check(!"PENDING_VERIFICATION".equals(current.get("verification")));
            check(!openTransfer(company));
            if (!"VERIFIED".equals(current.get("verification")))
                db.update("UPDATE companies SET name=?,legal_key=?,verification='PENDING_VERIFICATION' WHERE id=?",
                    proposed,legal,company);
            bump(company);
        }
        var id=db.queryForObject("""
            INSERT INTO company_verifications(company_id,submitted_by,legal_data)
            VALUES (?,?,jsonb_build_object('name',?::text,'key',?::text,'contact',?::text,'basis',?::text))
            RETURNING id
            """,UUID.class,company,actor.id(),proposed,legal,field(contact,180),field(basis,500));
        db.update("INSERT INTO verification_documents(verification_id,file_id,label) VALUES (?,?,'Đại diện')",
            id,files.attach(actor.id(),pdf));
        review.audit(actor,"SUBMIT","verification",id,"PENDING");
    }

    private boolean openTransfer(UUID company) {
        return db.queryForObject("""
            SELECT EXISTS(SELECT FROM handovers WHERE company_id=? AND state IN ('PENDING','UNDER_REVIEW'))
            """,Boolean.class,company);
    }

    record About(UUID company,Long rev,String about,String website) {}
    @PostMapping("/about")
    void about(@ModelAttribute("actor") Actor actor,@RequestBody About body) {
        lock(body.company(),body.rev());
        assignments.member(actor,body.company(),false);
        String site=body.website();
        if (site!=null && !site.isBlank() && (!site.matches("https?://[^\\s]+") || site.length()>300))
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Địa chỉ website không hợp lệ.");
        db.update("UPDATE companies SET about=?,website=?,rev=rev+1 WHERE id=?",
            field(body.about(),2000),site,body.company());
        review.audit(actor,"ABOUT","company",body.company(),"UPDATED");
    }

    record Invite(UUID company,Long rev,String email,String reason) {}
    @PostMapping("/invite")
    void invite(@ModelAttribute("actor") Actor actor,@RequestBody Invite input) {
        UUID company=input.company();
        lock(company,input.rev());
        check(!db.queryForObject("SELECT EXISTS(SELECT FROM company_verifications WHERE company_id=? AND state='PENDING')",
            Boolean.class,company));
        var id=assignments.invite(actor,company,input.email(),input.reason());
        bump(company);
        review.audit(actor,"INVITE","handover",id,"PENDING");
    }

    @PostMapping("/claim")
    void claim(@ModelAttribute("actor") Actor actor,@RequestParam String code,@RequestParam String basis,
               @RequestParam MultipartFile pdf) {
        assignments.verified(actor);
        var ids=db.queryForList("""
            SELECT id FROM companies WHERE legal_key=? AND verification='VERIFIED' FOR UPDATE
            """,UUID.class,key(code));
        check(ids.size()==1);
        UUID id=assignments.claim(actor,ids.get(0),basis,pdf);
        bump(ids.get(0));
        review.audit(actor,"PROOF","handover",id,"UNDER_REVIEW");
    }

    record Decision(UUID company,Long rev,String action,UUID target,String reason) {}
    @PostMapping("/decision")
    void decide(@ModelAttribute("actor") Actor actor,@RequestBody Decision body) {
        UUID company=body.company();
        review.require(actor);
        var current=lock(company,body.rev());
        review.independent(actor,company);
        String action=field(body.action(),40);
        String reason=field(body.reason(),500);
        switch (action) {
            case "VERIFIED","NEEDS_REVISION","REJECTED" -> {
                var rows=db.queryForList("""
                    UPDATE company_verifications SET reviewer_id=?,state=?,reason=?,decided_at=now(),rev=rev+1
                    WHERE id=? AND company_id=? AND state='PENDING' AND submitted_by<>?
                    RETURNING submitted_by,legal_data->>'key' AS code,legal_data->>'name' AS name
                    """,actor.id(),action,reason,body.target(),company,actor.id());
                check(rows.size()==1);
                var v=rows.get(0);
                if (action.equals("VERIFIED")) {
                    check(!db.queryForList("""
                        SELECT f.id FROM verification_documents d JOIN files f ON f.id=d.file_id
                        WHERE d.verification_id=? AND f.owner_id=? AND f.state='READY'
                        AND f.purpose='VERIFICATION' AND f.deleted_at IS NULL FOR SHARE OF f
                        """,body.target(),v.get("submitted_by")).isEmpty());
                    check(!duplicateKey((String)v.get("code"),company));
                    assignments.activate(company,(UUID)v.get("submitted_by"));
                    db.update("UPDATE companies SET verification='VERIFIED',name=?,legal_key=? WHERE id=?",
                        v.get("name"),v.get("code"),company);
                } else db.update("UPDATE companies SET verification=? WHERE id=? AND verification<>'VERIFIED'",action,company);
                review.audit(actor,"REVIEW","verification",body.target(),action);
            }
            case "APPROVE_HANDOVER","REJECT_HANDOVER" -> {
                assignments.decide(actor,company,body.target(),action.equals("APPROVE_HANDOVER"),reason);
                review.audit(actor,"TRANSFER","handover",body.target(),action);
            }
            case "SUSPEND","RESTORE" -> {
                boolean suspend=action.equals("SUSPEND");
                check((suspend?"ACTIVE":"SUSPENDED").equals(current.get("operation")));
                db.update("UPDATE companies SET operation=? WHERE id=?",suspend?"SUSPENDED":"ACTIVE",company);
                review.audit(actor,"OPERATION","company",company,action);
            }
            case "REMOVE_MEMBER" -> {
                assignments.suspend(company);
                review.audit(actor,"MEMBERSHIP","company",company,"SUSPENDED");
            }
            default -> throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Thao tác không hợp lệ.");
        }
        review.record(actor,company,null,action,reason);
        if (!action.equals("REMOVE_MEMBER")) bump(company);
    }

    @GetMapping("/documents/{id}")
    ResponseEntity<byte[]> document(@ModelAttribute("actor") Actor actor,@PathVariable UUID id) {
        var rows=db.queryForList("""
            SELECT v.company_id,v.submitted_by FROM verification_documents d
                JOIN company_verifications v ON v.id=d.verification_id WHERE d.file_id=?
            UNION ALL SELECT h.company_id,NULL FROM handover_proofs p JOIN handovers h ON h.id=p.handover_id
                WHERE p.file_id=? AND h.state='UNDER_REVIEW'
            """,id,id);
        if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy tài liệu.");
        var row=rows.get(0);
        UUID company=(UUID)row.get("company_id");
        if (actor.role().equals("ADMIN")) review.independent(actor,company);
        else {
            if (!actor.id().equals(row.get("submitted_by")))
                throw new ResponseStatusException(FORBIDDEN,"Không thể đọc tài liệu này.");
            assignments.member(actor,company,true);
        }
        var bytes=files.read(id);
        review.audit(actor,"DOWNLOAD","file",id,"ALLOWED");
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=verification.pdf")
            .header("X-Content-Type-Options","nosniff").header("Content-Type","application/pdf").body(bytes);
    }
}
