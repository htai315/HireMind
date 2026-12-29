package com.hiremind.modules.candidate.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.candidate.api.CandidateAccess;
import com.hiremind.modules.storage.api.ResumeFiles;
import org.springframework.web.multipart.MultipartFile;
import java.time.LocalDate;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.hiremind.modules.candidate.api.CandidateAccess.*;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT;

@RestController
@RequestMapping("/api/v1/candidate")
@Profile("!worker")
class ProfileController {
    private final CandidateAccess access;
    private final WorkIdentity identity;
    private final JdbcTemplate db;
    private final ResumeFiles files;
    ProfileController(CandidateAccess access,WorkIdentity identity,JdbcTemplate db,ResumeFiles files) {
        this.access=access; this.identity=identity; this.db=db; this.files=files;
    }

    @PostMapping("/avatar")
    @Transactional
    void avatar(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
                @RequestParam Long rev,@RequestParam(required=false) MultipartFile file,
                @RequestParam(defaultValue="false") boolean remove) {
        UUID user=access.user(secret);
        if (!remove && file==null) throw invalid();
        UUID photo=remove?null:files.avatar(user,file);
        UUID id=access.lock(user);
        db.update("""
            UPDATE files SET state='DELETED',deleted_at=now(),rev=rev+1
            WHERE id=(SELECT avatar_id FROM candidates WHERE id=?) AND owner_id=? AND purpose='PHOTO'
            """,id,user);
        require(db.update("UPDATE candidates SET avatar_id=?,rev=rev+1 WHERE id=? AND rev=?",photo,id,rev)==1);
    }

    @GetMapping(value="/avatar",produces="image/png")
    byte[] photo(@CookieValue(value="HM_SESSION",defaultValue="") String secret) {
        UUID user=access.user(secret);
        UUID photo=db.queryForList("SELECT avatar_id FROM candidates WHERE user_id=? AND avatar_id IS NOT NULL",
            UUID.class,user).stream().findFirst().orElseThrow(CandidateAccess::missing);
        return files.avatar(user,photo);
    }

    @GetMapping
    Map<String,Object> profile(@CookieValue(value="HM_SESSION",defaultValue="") String secret) {
        UUID user=access.user(secret);
        var profile=db.queryForMap("""
            SELECT u.display_name,coalesce(c.contact_email,u.email) AS email,c.phone,c.bio,
            coalesce(c.readiness,'NOT_LOOKING') AS readiness,c.available_on::text AS available,
            c.notice_days,c.relocation,c.onsite,c.timezone,coalesce(c.rev,1) AS rev,c.id,c.avatar_id
            FROM users u LEFT JOIN candidates c ON c.user_id=u.id WHERE u.id=?
            """,user);
        Object id=profile.get("id");
        var entries=db.queryForList("""
            SELECT id,kind,title AS name,details->>'text' AS detail,NULL::text AS option,
                   NULL::text AS start,NULL::text AS ending,false AS ongoing,rev,created_at
            FROM profile_items WHERE candidate_id=?
            UNION ALL SELECT id,'GOAL',target_position,target_level,mode,NULL,NULL,false,rev,created_at
            FROM career_goals WHERE candidate_id=?
            UNION ALL SELECT id,kind,criteria->>'value',criteria->>'detail',importance,NULL,NULL,false,rev,created_at
            FROM preferences WHERE candidate_id=?
            UNION ALL SELECT id,'WORK',employer,title,kind,started_on::text,ended_on::text,ongoing,rev,created_at
            FROM experiences WHERE candidate_id=?
            UNION ALL SELECT id,'PROJECT',name,description,link,started_on::text,ended_on::text,false,rev,created_at
            FROM projects WHERE candidate_id=?
            ORDER BY created_at,id
            """,id,id,id,id,id);
        var skills=db.queryForList("""
            SELECT cs.id,cs.rev,s.name,cs.learning FROM candidate_skills cs JOIN skills s ON s.id=cs.skill_id
            WHERE cs.candidate_id=? ORDER BY s.name
            """,id);
        return Map.of("profile",profile,"entries",entries,"skills",skills);
    }

    record Personal(Long rev,String email,String phone,String bio,String readiness,LocalDate available,
                    Integer notice,boolean relocation,boolean onsite,String timezone) {}

    @PostMapping("/profile")
    @Transactional
    void save(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@RequestBody Personal p) {
        UUID id=access.lock(access.user(secret));
        if (!List.of("NOT_LOOKING","ACTIVELY_LOOKING","OPEN_TO_OPPORTUNITIES","TEMPORARILY_PAUSED")
            .contains(field(p.readiness(),40)) || (p.notice()!=null && p.notice()<0)) throw invalid();
        require(db.update("""
            UPDATE candidates SET contact_email=?,phone=?,bio=?,readiness=?,available_on=?,notice_days=?,
            relocation=?,onsite=?,timezone=?,rev=rev+1 WHERE id=? AND rev=?
            """,identity.normalize(p.email()),optional(p.phone(),40),optional(p.bio(),3000),p.readiness(),
            p.available(),p.notice(),p.relocation(),p.onsite(),optional(p.timezone(),80),id,p.rev())==1);
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(UNPROCESSABLE_CONTENT,"Kiểm tra loại dữ liệu và các mốc thời gian.");
    }

    record Entry(UUID id,Long rev,String kind,String name,String detail,String option,
                 LocalDate start,LocalDate ending,Boolean ongoing,Boolean remove) {}

    @PostMapping("/entry")
    @Transactional
    void entry(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@RequestBody Entry e) {
        UUID owner=access.lock(access.user(secret));
        String kind=field(e.kind(),24);
        String table=switch (kind) {
            case "EDUCATION","CERTIFICATE","LANGUAGE","LINK" -> "profile_items";
            case "GOAL" -> "career_goals";
            case "LOCATION","MODE","SALARY","SKILL","TIMEZONE","FREQUENCY" -> "preferences";
            case "WORK" -> "experiences";
            case "PROJECT" -> "projects";
            default -> throw invalid();
        };
        if (Boolean.TRUE.equals(e.remove())) {
            require(db.update("DELETE FROM "+table+" WHERE candidate_id=? AND id=? AND rev=?",owner,e.id(),e.rev())==1);
            return;
        }
        String title=field(e.name(),180), detail=optional(e.detail(),2000), option=optional(e.option(),300);
        if (e.start()!=null && e.ending()!=null && e.start().isAfter(e.ending())) throw invalid();
        String fields,values;
        Object[] args;
        switch (table) {
            case "experiences" -> {
                if (!List.of("PART_TIME","FULL_TIME","INTERN","FREELANCE").contains(field(option,20))
                        || (Boolean.TRUE.equals(e.ongoing()) && e.ending()!=null)) throw invalid();
                fields="employer,title,kind,started_on,ended_on,ongoing";
                values="?,?,?,?,?,?";
                args=new Object[]{title,field(detail,180),option,e.start(),e.ending(),Boolean.TRUE.equals(e.ongoing())};
            }
            case "projects" -> {
                fields="name,description,link,started_on,ended_on";
                values="?,?,?,?,?";
                args=new Object[]{title,field(detail,2000),option,e.start(),e.ending()};
            }
            case "career_goals" -> {
                if (!List.of("CURRENT","TARGET","MIXED").contains(field(option,20))) throw invalid();
                fields="target_position,target_level,mode";
                values="?,?,?";
                args=new Object[]{title,detail,option};
            }
            case "preferences" -> {
                if (!List.of("PREFERRED","REQUIRED").contains(field(option,20))) throw invalid();
                fields="kind,importance,criteria";
                values="?,?,jsonb_build_object('value',?::text,'detail',?::text)";
                args=new Object[]{kind,option,title,detail};
            }
            default -> {
                fields="kind,title,details";
                values="?,?,jsonb_build_object('text',?::text)";
                args=new Object[]{kind,title,detail};
            }
        }
        // All SQL fragments come from the fixed table switch. Edits preserve the original row id.
        var params=new ArrayList<>(Arrays.asList(args));
        params.add(owner);
        if (e.id()==null) {
            db.update("INSERT INTO "+table+"("+fields+",candidate_id) VALUES("+values+",?)",params.toArray());
        } else {
            params.add(e.id()); params.add(e.rev());
            require(db.update("UPDATE "+table+" SET ("+fields+")=ROW("+values+"),rev=rev+1 "
                +"WHERE candidate_id=? AND id=? AND rev=?",params.toArray())==1);
        }
    }

    record Skill(UUID id,Long rev,String name,Boolean learning,Boolean remove) {}
    @PostMapping("/skills")
    @Transactional
    void skill(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@RequestBody Skill input) {
        UUID id=access.lock(access.user(secret));
        if (Boolean.TRUE.equals(input.remove())) {
            db.update("""
                DELETE FROM skill_evidence e USING candidate_skills cs WHERE e.candidate_skill_id=cs.id
                AND cs.id=? AND cs.candidate_id=? AND cs.rev=?
                """,input.id(),id,input.rev());
            require(db.update("DELETE FROM candidate_skills WHERE id=? AND candidate_id=? AND rev=?",
                input.id(),id,input.rev())==1);
            return;
        }
        String name=field(input.name(),80).replaceAll("\\s+"," ");
        String normalized=name.toLowerCase(Locale.ROOT);
        var approved=db.queryForList("""
            SELECT s.id FROM skills s LEFT JOIN skill_aliases a ON a.skill_id=s.id AND a.retired_at IS NULL
            WHERE s.state='APPROVED' AND (s.normalized_name=? OR a.alias_norm=?) LIMIT 1
            """,UUID.class,normalized,normalized);
        UUID skill=approved.isEmpty()?db.queryForObject("""
            INSERT INTO skills(name,normalized_name) VALUES (?,?) ON CONFLICT(normalized_name)
            DO UPDATE SET normalized_name=excluded.normalized_name RETURNING id
            """,UUID.class,name,normalized):approved.get(0);
        UUID row=db.queryForObject("""
            INSERT INTO candidate_skills(candidate_id,skill_id,learning) VALUES (?,?,?) RETURNING id
            """,UUID.class,id,skill,Boolean.TRUE.equals(input.learning()));
        db.update("INSERT INTO skill_evidence(candidate_skill_id,kind) VALUES (?,?)",
            row,Boolean.TRUE.equals(input.learning())?"LEARNING":"SELF_DECLARED");
    }
}
