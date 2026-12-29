package com.hiremind.modules.ai.internal;

import com.hiremind.modules.storage.api.ResumeFiles;
import com.hiremind.modules.ai.api.SearchModels;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.*;
import tools.jackson.databind.ObjectMapper;

@Component
@Profile("worker")
class MatchWorker {
    static final String MODEL=SearchModels.ENCODER;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ResumeFiles files;
    private final RestClient ai;

    MatchWorker(JdbcTemplate db,TransactionTemplate tx,ResumeFiles files,@Value("${AI_BASE_URL:http://ai:8000}") String url) {
        this.db=db; this.tx=tx; this.files=files;
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(30000);
        ai=RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    record Task(UUID id,UUID grant,UUID version,UUID user,UUID file,long rev,int attempt,UUID parse) {}
    record Chunk(String section,Integer page,String text) {}
    record Extraction(List<Chunk> chunks,List<String> issues) {}
    record Passage(UUID requirement,String section,Integer page,String text) {}
    record Batch(String model_key,List<float[]> vectors) {}

    Task claim() {
        var tasks=db.query("""
            SELECT m.id,m.grant_id,m.job_version_id,m.owner_id,m.file_id,t.rev+1,m.attempts+1,m.parse_task_id
            FROM ai_tasks t JOIN active_matches m ON m.id=t.id
            WHERE m.model_key=? AND (t.state='QUEUED' OR (t.state='RUNNING' AND m.lease_until<now()))
            ORDER BY t.created_at LIMIT 1 FOR UPDATE OF t SKIP LOCKED
            """,(r,n)->new Task(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getObject(3,UUID.class),
                r.getObject(4,UUID.class),r.getObject(5,UUID.class),r.getLong(6),r.getInt(7),r.getObject(8,UUID.class)),MODEL);
        if(tasks.isEmpty()) return null;
        Task task=tasks.get(0);
        if(task.attempt()>3) {
            db.update("UPDATE ai_tasks SET state='FAILED',error_code='TIMEOUT',rev=rev+1,finished_at=now() WHERE id=?",task.id());
            return null;
        }
        db.update("UPDATE ai_tasks SET state='RUNNING',rev=rev+1 WHERE id=?",task.id());
        db.update("UPDATE match_runs SET attempts=?,lease_until=now()+interval '3 minutes' WHERE task_id=?",task.attempt(),task.id());
        return task;
    }

    private boolean active(Task t) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT FROM active_matches WHERE id=? AND rev=? AND state='RUNNING'
                AND lease_until>now() AND model_key=?)
            """,Boolean.class,t.id(),t.rev(),MODEL));
    }

    static void validate(Batch batch,int count) {
        if(batch==null || !MODEL.equals(batch.model_key()) || batch.vectors()==null || batch.vectors().size()!=count)
            throw new IllegalArgumentException("Invalid encoder contract");
        batch.vectors().forEach(SearchModels::validate);
    }

    private Extraction extract(Task t) {
        if(t.parse()!=null) {
            var chunks=db.query("""
                SELECT c.section_key,c.page_no,c.body FROM active_matches m
                JOIN source_chunks c ON c.task_id=m.parse_task_id AND c.resume_version_id=m.resume_version_id
                WHERE m.id=? AND m.rev=? ORDER BY c.chunk_no
                """,(r,n)->new Chunk(r.getString(1),r.getObject(2,Integer.class),r.getString(3)),t.id(),t.rev());
            var issues=db.queryForList("""
                SELECT jsonb_array_elements_text(p.issues) FROM active_matches m JOIN resume_parse_runs p ON p.task_id=m.parse_task_id
                WHERE m.id=? AND m.rev=?
                """,String.class,t.id(),t.rev());
            if(chunks.isEmpty() && issues.isEmpty()) throw new IllegalStateException("Missing CV source");
            return new Extraction(chunks,issues);
        }
        var form=new LinkedMultiValueMap<String,Object>();
        form.add("file",new ByteArrayResource(files.read(t.user(),t.file())) {
            @Override public String getFilename(){return "document";}
        });
        if(!active(t)) throw new IllegalStateException("Grant changed");
        return ai.post().uri("/internal/resumes/parse").contentType(MediaType.MULTIPART_FORM_DATA)
            .body(form).retrieve().body(Extraction.class);
    }

    @Scheduled(fixedDelay=1200)
    public void run() {
        Task t=tx.execute(s->claim());
        if(t==null) return;
        try {
            if(!active(t)) return;
            Extraction input=extract(t);
            if(input==null || input.chunks()==null || input.issues()==null || input.chunks().size()>1500)
                throw new IllegalArgumentException("Invalid extraction");
            if(!active(t)) return;
            var rows=new ArrayList<Passage>();
            for(var c:input.chunks()) rows.add(new Passage(null,c.section(),c.page(),c.text()));
            rows.addAll(db.query("""
                SELECT id,wording FROM requirements WHERE job_version_id=? AND kind='LEAF' ORDER BY position,id
                """,(r,n)->new Passage(r.getObject(1,UUID.class),"JD",null,r.getString(2)),t.version()));
            var vectors=new ArrayList<float[]>();
            for(int i=0;i<rows.size();i+=32) {
                var texts=rows.subList(i,Math.min(i+32,rows.size())).stream().map(Passage::text).toList();
                if(!active(t)) return;
                try {
                    Batch batch=ai.post().uri("/internal/embeddings").contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("model_key",MODEL,"texts",texts)).retrieve().body(Batch.class);
                    validate(batch,texts.size());
                    vectors.addAll(batch.vectors());
                } catch(HttpServerErrorException | ResourceAccessException e) {
                    if(t.attempt()<3) throw e;
                    vectors.clear();
                    break;
                } catch(HttpClientErrorException e) {
                    if(e.getStatusCode().value()!=422) throw e;
                    // Do not truncate a requirement or mix partial batches.
                    vectors.clear();
                    break;
                }
            }
            tx.executeWithoutResult(s->publish(t,rows,vectors,input.issues()));
        } catch(RuntimeException error) {
            boolean retry=t.attempt()<3 && (error instanceof ResourceAccessException || error instanceof HttpServerErrorException);
            db.update("""
                UPDATE ai_tasks SET state=?,rev=rev+1,error_code='MATCH_FAILED',finished_at=CASE WHEN ? THEN NULL ELSE now() END
                WHERE id=? AND state='RUNNING' AND rev=?
                """,retry?"QUEUED":"FAILED",retry,t.id(),t.rev());
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("match.failed attempt={} type={}",t.attempt(),error.getClass().getSimpleName());
        }
    }

    void publish(Task t,List<Passage> rows,List<float[]> vectors,List<String> issues) {
        // Same lock order as the revocation trigger. A renewed grant cannot revive a stale lease.
        db.queryForList("SELECT id FROM consent_grants WHERE id=? FOR SHARE",t.grant());
        db.queryForList("SELECT id FROM ai_tasks WHERE id=? FOR UPDATE",t.id());
        if(!active(t)) return;
        boolean ready=!vectors.isEmpty();
        if(ready) validate(new Batch(MODEL,vectors),rows.size());
        var args=new ArrayList<Object[]>();
        for(int i=0;i<rows.size();i++) {
            var p=rows.get(i);
            args.add(new Object[]{t.id(),t.version(),i,p.requirement(),p.section(),p.page(),p.text(),
                ready?Arrays.toString(vectors.get(i)):null,ready?MODEL:null});
        }
        db.batchUpdate("""
            INSERT INTO match_passages(task_id,job_version_id,chunk_no,requirement_id,section_key,page_no,body,embedding,model_key)
            VALUES (?,?,?,?,?,?,?,?::vector(384),?)
            """,args);
        if(!active(t)) throw new IllegalStateException("Match scope changed");
        db.update("UPDATE match_runs SET issues=?::jsonb,vector_ready=?,lease_until=NULL WHERE task_id=?",
            new ObjectMapper().writeValueAsString(issues),ready,t.id());
        db.update("""
            UPDATE ai_tasks SET state='SUCCEEDED',rev=rev+1,error_code=NULL,finished_at=now(),
                model_config=model_config||jsonb_build_object('passages',?::int) WHERE id=?
            """,rows.size(),t.id());
    }
}
