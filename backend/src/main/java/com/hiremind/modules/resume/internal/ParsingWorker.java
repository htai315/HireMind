package com.hiremind.modules.resume.internal;

import com.hiremind.modules.storage.api.ResumeFiles;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
@Profile("worker")
@EnableScheduling
class ParsingWorker {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ResumeFiles files;
    private final RestClient ai;

    ParsingWorker(JdbcTemplate db,TransactionTemplate tx,ResumeFiles files,
                  @Value("${AI_BASE_URL:http://ai:8000}") String url) {
        this.db=db; this.tx=tx; this.files=files;
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(30000);
        ai=RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    record Job(UUID id,UUID user,UUID candidate,UUID file,UUID version,long revision,int attempt) {}
    record Chunk(String section,Integer page,String text) {}
    record Result(List<Chunk> chunks,List<String> issues) {}

    Job claim() {
        var rows=db.query("""
            SELECT t.id,t.actor_id,p.candidate_id,p.file_id,t.resume_version_id,t.rev,r.attempts
            FROM ai_tasks t JOIN active_cv_parses p ON p.id=t.id JOIN resume_parse_runs r ON r.task_id=t.id
            WHERE t.state='QUEUED' OR (t.state='RUNNING' AND r.lease_until<now())
            ORDER BY t.created_at LIMIT 1 FOR UPDATE OF t SKIP LOCKED
            """,(rs,n)->new Job(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),
                rs.getObject(4,UUID.class),rs.getObject(5,UUID.class),rs.getLong(6)+1,rs.getInt(7)+1));
        if (rows.isEmpty()) return null;
        Job job=rows.get(0);
        if (job.attempt()>3) {
            db.update("UPDATE ai_tasks SET state='FAILED',error_code='TIMEOUT',rev=rev+1,finished_at=now() WHERE id=?",job.id());
            return null;
        }
        db.update("UPDATE ai_tasks SET state='RUNNING',rev=rev+1 WHERE id=?",job.id());
        db.update("UPDATE resume_parse_runs SET attempts=?,lease_until=now()+interval '2 minutes' WHERE task_id=?",
            job.attempt(),job.id());
        return job;
    }

    private boolean active(Job job) {
        return db.queryForObject("""
            SELECT EXISTS(SELECT FROM active_cv_parses WHERE id=? AND state='RUNNING' AND rev=?)
            """,Boolean.class,job.id(),job.revision());
    }

    @Scheduled(fixedDelay=1500)
    public void parse() {
        Job job=tx.execute(status->claim());
        if (job==null) return;
        try {
            if (!active(job)) return;
            byte[] document=files.read(job.user(),job.file());
            var body=new LinkedMultiValueMap<String,Object>();
            body.add("file",new ByteArrayResource(document) {
                @Override public String getFilename() { return "document"; }
            });
            if (!active(job)) return;
            Result result=ai.post().uri("/internal/resumes/parse").contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body).retrieve().body(Result.class);
            if (result==null || result.chunks()==null || result.issues()==null || result.chunks().size()>1500)
                throw new IllegalStateException("Invalid parser response");
            tx.executeWithoutResult(status->complete(job,result));
        } catch (RuntimeException ex) {
            boolean retry=job.attempt()<3 && !(ex instanceof HttpClientErrorException);
            db.update("""
                UPDATE ai_tasks SET state=?,error_code='PARSE_FAILED',finished_at=CASE WHEN ? THEN NULL ELSE now() END,rev=rev+1
                WHERE id=? AND rev=? AND state='RUNNING'
                """,retry?"QUEUED":"FAILED",retry,job.id(),job.revision());
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("resume.parse.failed attempt={} type={}",
                job.attempt(),ex.getClass().getSimpleName());
        }
    }

    void complete(Job job,Result result) {
        // Match the lock order used by archive and revoke. Old leases cannot publish.
        db.queryForObject("SELECT id FROM candidates WHERE id=? FOR UPDATE",UUID.class,job.candidate());
        if (db.queryForList("""
            SELECT id FROM active_cv_parses WHERE id=? AND rev=? AND state='RUNNING' FOR SHARE
            """,job.id(),job.revision()).isEmpty()) return;
        int n=0;
        for (var chunk:result.chunks()) {
            db.update("""
                INSERT INTO source_chunks(task_id,resume_version_id,section_key,page_no,chunk_no,body,content_hash)
                VALUES (?,?,?,?,?,?,encode(sha256(convert_to(?,'UTF8')),'hex'))
                """,job.id(),job.version(),chunk.section(),chunk.page(),++n,chunk.text(),chunk.text());
        }
        db.update("UPDATE resume_parse_runs SET issues=?::jsonb,lease_until=NULL WHERE task_id=?",
            new tools.jackson.databind.ObjectMapper().writeValueAsString(result.issues()),job.id());
        db.update("UPDATE ai_tasks SET state='SUCCEEDED',error_code=NULL,finished_at=now(),rev=rev+1 WHERE id=?",job.id());
    }
}
