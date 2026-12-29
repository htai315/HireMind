package com.hiremind.modules.job.internal;

import com.hiremind.modules.ai.api.SearchModels;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@Profile("worker")
class JobIndexWorker {
    record Lease(UUID version,long rev) {}
    record Part(String section,String text) {}
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final SearchModels models;
    JobIndexWorker(JdbcTemplate db,TransactionTemplate tx,SearchModels models){
        this.db=db; this.tx=tx; this.models=models;
    }

    Lease claim(){
        return db.query("""
            WITH next AS (
                SELECT r.version_id FROM job_embedding_runs r JOIN public_jobs j ON j.version_id=r.version_id
                WHERE (r.completed_at IS NULL OR r.model_key IS DISTINCT FROM ?)
                    AND (r.lease_until IS NULL OR r.lease_until<now())
                ORDER BY r.attempts,j.published_at DESC LIMIT 1 FOR UPDATE OF r SKIP LOCKED
            )
            UPDATE job_embedding_runs r SET attempts=CASE WHEN attempts>=3 THEN 1 ELSE attempts+1 END,
                lease_until=now()+interval '3 minutes',rev=rev+1 FROM next
            WHERE r.version_id=next.version_id RETURNING r.version_id,r.rev
            """,(r,n)->new Lease(r.getObject(1,UUID.class),r.getLong(2)),SearchModels.ENCODER)
            .stream().findFirst().orElse(null);
    }

    static void split(List<Part> parts,String section,String text){
        if(text==null) return;
        text=text.strip();
        while(!text.isEmpty()){
            int end=text.offsetByCodePoints(0,Math.min(96,text.codePointCount(0,text.length())));
            if(end<text.length() && text.lastIndexOf(' ',end)>48) end=text.lastIndexOf(' ',end);
            parts.add(new Part(section,text.substring(0,end)));
            text=text.substring(end).stripLeading();
        }
    }

    @Scheduled(fixedDelay=1200)
    void index(){
        Lease lease=tx.execute(s->claim());
        if(lease==null) return;
        try {
            var docs=db.queryForList("""
                SELECT concat_ws(' ',title,position,level) AS title,mandatory,preferred,description,experience
                FROM public_jobs WHERE version_id=?
                """,lease.version());
            if(docs.isEmpty()) return;
            List<Part> parts=new ArrayList<>();
            for(String key:List.of("title","mandatory","preferred","description","experience"))
                split(parts,key,(String)docs.get(0).get(key));
            var vectors=new ArrayList<float[]>();
            for(int i=0;i<parts.size();i+=32) {
                if(!Boolean.TRUE.equals(db.queryForObject("""
                    SELECT EXISTS(SELECT FROM public_jobs p JOIN job_embedding_runs r USING(version_id)
                        WHERE p.version_id=? AND r.rev=? AND r.lease_until>now())
                    """,Boolean.class,lease.version(),lease.rev()))) return;
                vectors.addAll(models.embed(parts.subList(i,Math.min(i+32,parts.size())).stream().map(Part::text).toList()));
            }
            tx.executeWithoutResult(s->publish(lease,parts,vectors));
        } catch(RuntimeException ex) {
            db.update("""
                UPDATE job_embedding_runs SET lease_until=now()+CASE WHEN attempts>=3 THEN interval '30 minutes'
                    ELSE interval '10 seconds' END WHERE version_id=? AND rev=?
                """,lease.version(),lease.rev());
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("job.index.failed type={}",ex.getClass().getSimpleName());
        }
    }

    void publish(Lease lease,List<Part> parts,List<float[]> vectors) {
        if(parts.isEmpty() || parts.size()!=vectors.size()) throw new IllegalArgumentException("Incomplete index");
        if(db.update("""
            UPDATE job_embedding_runs r SET completed_at=now(),model_key=?,lease_until=NULL,rev=rev+1
            WHERE version_id=? AND rev=? AND lease_until>now()
              AND EXISTS(SELECT FROM public_jobs j WHERE j.version_id=r.version_id)
            """,SearchModels.ENCODER,lease.version(),lease.rev())==0) return;
        db.update("DELETE FROM job_embeddings WHERE version_id=?",lease.version());
        var rows=new ArrayList<Object[]>();
        for(int i=0;i<parts.size();i++){
            SearchModels.validate(vectors.get(i));
            rows.add(new Object[]{lease.version(),i,parts.get(i).section(),parts.get(i).text(),
                Arrays.toString(vectors.get(i)),SearchModels.ENCODER});
        }
        db.batchUpdate("""
            INSERT INTO job_embeddings(version_id,ordinal,section,body,embedding,model_key)
            VALUES (?,?,?,?,?::vector(384),?)
            """,rows);
    }
}
