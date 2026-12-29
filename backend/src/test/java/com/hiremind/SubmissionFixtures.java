package com.hiremind;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public final class SubmissionFixtures {
    private SubmissionFixtures() {}
    public static UUID posting(JdbcTemplate db,UUID company) {
        UUID job=db.queryForObject("""
            INSERT INTO jobs(company_id,owner_member_id)
            SELECT company_id,member_id FROM recruiting_companies WHERE company_id=? RETURNING id
            """,UUID.class,company);
        version(db,job,true);
        return job;
    }
    public static UUID version(JdbcTemplate db,UUID job,boolean publish) {
        return version(db,job,publish,"Junior","Backend");
    }
    public static UUID version(JdbcTemplate db,UUID job,boolean publish,String level,String position) {
        UUID v=db.queryForObject("""
            INSERT INTO job_versions(job_id,version_no,title,description,position,level,employment,experience,
                work_mode,onsite_frequency,timezone,relocation,flexible,benefits,process,headcount,proposed_end)
            SELECT ?,coalesce(max(version_no),0)+1,'Java Backend','Java',?,?,'FULL_TIME','1',
                'REMOTE','NONE','UTC',false,false,'','',1,now()+interval '2 days' FROM job_versions WHERE job_id=? RETURNING id
            """,UUID.class,job,position,level,job);
        db.update("INSERT INTO job_salaries(job_version_id,kind,period) VALUES (?,'NEGOTIABLE','MONTH')",v);
        if (publish) {
            db.update("UPDATE job_versions SET state='APPROVED',published_at=now() WHERE id=?",v);
            db.update("UPDATE jobs SET state='OPEN',current_version_id=?,closes_at=now()+interval '2 days' WHERE id=?",v,job);
        }
        return v;
    }
    public static UUID cv(JdbcTemplate db,UUID user) {
        db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code='CANDIDATE' ON CONFLICT DO NOTHING",user);
        db.update("INSERT INTO candidates(id,user_id) VALUES (?,?)",user,user);
        db.update("INSERT INTO resumes(id,candidate_id,name,slot) VALUES (?,?,'Demo',1)",user,user);
        return cvVersion(db,user,1);
    }
    public static UUID cvVersion(JdbcTemplate db,UUID user,int number) {
        UUID file=db.queryForObject("""
            INSERT INTO files(owner_id,object_key,media_type,byte_size,checksum,purpose,state)
            VALUES (?,?,'application/pdf',123,'fixture','RESUME','READY') RETURNING id
            """,UUID.class,user,UUID.randomUUID().toString());
        return db.queryForObject("""
            INSERT INTO resume_versions(resume_id,candidate_id,version_no,file_id,original_name)
            VALUES (?,?,?,?, 'Test.pdf') RETURNING id
            """,UUID.class,user,user,number,file);
    }
}
