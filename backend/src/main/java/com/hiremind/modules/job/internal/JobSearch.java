package com.hiremind.modules.job.internal;

import com.hiremind.modules.ai.api.SearchModels;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import static com.hiremind.modules.job.internal.DiscoveryController.Personal;

@Service
@Profile("!worker")
class JobSearch {
    private final JdbcTemplate db;
    private final DiscoveryController discovery;
    private final SearchModels models;

    JobSearch(JdbcTemplate db,DiscoveryController discovery,SearchModels models){
        this.db=db; this.discovery=discovery; this.models=models;
    }

    private static final String ELIGIBLE="""
        SELECT j.id,j.version_id,j.version_no,j.company_id,j.company,j.title,j.level,j.office,j.allowed,j.work_mode,
            j.onsite_frequency,j.period,j.kind,j.floor_vnd,j.ceiling_vnd,j.basis,j.published_at,j.closes_at,
            j.employment,j.position,j.experience,j.mandatory,d.keywords,d.public_text,d.search_vector
        FROM public_jobs j JOIN job_search_documents d ON d.job_id=j.id AND d.job_version_id=j.version_id
        WHERE NOT EXISTS(SELECT FROM discovery_choices x WHERE x.candidate_id=?
            AND ((x.kind='HIDE_COMPANY' AND x.company_id=j.company_id) OR (x.kind='HIDE_JOB' AND x.job_id=j.id)))
        """;

    // The two windows rank jobs, never individual chunks. Missing branches contribute zero.
    private static final String FUSION="""
        ), words AS (
            SELECT e.id,row_number() OVER (ORDER BY ts_rank(e.search_vector,q.terms) DESC,e.published_at DESC,e.id) AS pos
            FROM eligible e CROSS JOIN q WHERE %s
        ), nearest AS (
            SELECT e.id,b.body,b.section,b.ordinal,b.embedding <=> q.vec AS distance
            FROM eligible e JOIN job_embeddings b ON b.version_id=e.version_id CROSS JOIN q
            WHERE q.vec IS NOT NULL AND b.model_key=?
        ), best AS (
            SELECT id,min(distance) AS distance,
                (array_agg(body ORDER BY distance,ordinal))[1] AS evidence,
                (array_agg(section ORDER BY distance,ordinal))[1] AS section,
                (array_agg(body ORDER BY distance,ordinal))[2] AS secondary
            FROM nearest GROUP BY id ORDER BY min(distance),id LIMIT 100
        ), semantic AS (
            SELECT *,row_number() OVER (ORDER BY distance,id) AS pos FROM best
        )
        SELECT e.*,w.pos AS keyword_rank,s.pos AS vector_rank,s.evidence,s.section,s.secondary,
            coalesce(1.0/(60+w.pos),0)+coalesce(1.0/(60+s.pos),0) AS score
        FROM eligible e LEFT JOIN words w ON w.id=e.id LEFT JOIN semantic s ON s.id=e.id
        WHERE w.id IS NOT NULL OR s.id IS NOT NULL
        ORDER BY %s e.published_at DESC,e.id LIMIT ? OFFSET ?
        """;

    private void verify(String secret,Personal source) {
        if(source!=null && (!source.candidate().equals(discovery.viewer(secret))
            || !source.equals(discovery.profile(source.candidate()))))
            throw new ResponseStatusException(CONFLICT,"Hồ sơ hoặc quyền đã thay đổi. Hãy tải lại gợi ý.");
    }

    Map<String,Object> run(String secret,Map<String,String> params){
        int page;
        long minimum;
        try {
            page=Integer.parseInt(params.getOrDefault("page","0"));
            minimum=Long.parseLong(params.getOrDefault("minimum","0"));
        } catch(NumberFormatException ex){throw new ResponseStatusException(BAD_REQUEST,"Kiểm tra trang và mức lương.");}
        JobDraft.valid(page>=0 && page<100000 && minimum>=0 && params.values().stream().allMatch(v->v.length()<=160),
            "Kiểm tra bộ lọc tìm việc.");
        UUID candidate=discovery.viewer(secret);
        String mode=params.getOrDefault("mode","keyword");
        JobDraft.valid(Set.of("keyword","hybrid","personal").contains(mode),"Chọn cách tìm việc.");
        Personal source=mode.equals("personal")?discovery.profile(candidate):null;
        String query=params.getOrDefault("q","").strip();
        if(source!=null) query=(query+" "+source.terms()).strip();
        StringBuilder eligible=new StringBuilder(ELIGIBLE);
        var filters=new ArrayList<Object>();
        filters.add(candidate);
        JobFilters.append(eligible,filters,params,minimum);
        if(source!=null) JobFilters.required(eligible,filters,source.required());
        if("true".equals(params.get("saved"))){
            if(candidate==null) return Map.of("items",List.of(),"more",false,"outcome","KEYWORD");
            eligible.append(" AND EXISTS(SELECT FROM discovery_choices x WHERE x.candidate_id=? AND x.job_id=j.id AND x.kind='SAVE')");
            filters.add(candidate);
        }
        boolean hybrid=!mode.equals("keyword") && !query.isEmpty();
        var settings=db.queryForMap("SELECT rerank,rev FROM ranking_settings");
        boolean rerank=hybrid && Boolean.TRUE.equals(settings.get("rerank")) && !"off".equals(params.get("rerank"));
        String sort=params.getOrDefault("sort","relevant");
        String order="salary".equals(sort)&&minimum>0?"e.floor_vnd DESC NULLS LAST,":"new".equals(sort)?"":"score DESC,";
        rerank=rerank && order.startsWith("score");
        String vector=null;
        if(hybrid){
            verify(secret,source);
            try {
                vector=Arrays.toString(models.embed(List.of(query)).get(0));
            }catch(RestClientException|IllegalArgumentException unavailable){ /* Keyword results stay available. */ }
        }
        String lex=query.isBlank()?"true":"e.search_vector @@ q.terms";
        if(source==null && (query.contains("+")||query.contains("#")||query.contains(".")))
            lex="strpos(e.keywords || ' ' || e.public_text,q.literal)>0";
        String words=source==null?"plainto_tsquery('simple',unaccent(lower(?)))":
            "websearch_to_tsquery('simple',regexp_replace(unaccent(lower(?)), '[[:space:]]+', ' OR ', 'g'))";
        // Allow PostgreSQL to push the keyword predicate down to the search document index.
        String materialize=vector==null?"NOT MATERIALIZED":"MATERIALIZED";
        String sql="WITH q AS (SELECT "+words+" AS terms,unaccent(lower(?)) AS literal,?::vector(384) AS vec), eligible AS "+materialize+" ("
            +eligible+FUSION.formatted(lex,order);
        int offset=page*12;
        boolean head=rerank && vector!=null && offset<15;
        var args=new ArrayList<Object>();
        Collections.addAll(args,query,query,vector);
        args.addAll(filters);
        Collections.addAll(args,SearchModels.ENCODER,head?Math.max(15,offset+13):13,head?0:offset);
        var hits=db.queryForList(sql,args.toArray());
        String outcome=!hybrid?"KEYWORD":vector==null?"KEYWORD_FALLBACK":"RRF";
        if(vector!=null && !hits.isEmpty() && hits.stream().noneMatch(r->r.get("vector_rank")!=null))
            outcome="KEYWORD_FALLBACK";
        if(head && !hits.isEmpty() && outcome.equals("RRF")){
            verify(secret,source);
            try {
                rank(query,hits);
                outcome="RERANKED";
            }catch(RestClientException|IllegalArgumentException unavailable){outcome="RRF_FALLBACK";}
        }
        if(hybrid) {
            db.update("""
                INSERT INTO search_metrics(mode,model_key,ranker_key,config_rev,outcome) VALUES (?,?,?,?,?)
                ON CONFLICT(day,mode,model_key,ranker_key,config_rev,outcome)
                DO UPDATE SET runs=search_metrics.runs+1
                """,mode,SearchModels.ENCODER,rerank?SearchModels.RANKER:"OFF",settings.get("rev"),outcome);
        }
        int from=head?Math.min(offset,hits.size()):0;
        var items=new ArrayList<>(hits.subList(from,Math.min(from+12,hits.size())));
        if(!items.isEmpty()){
            var finalArgs=new ArrayList<>(filters);
            for(var hit:items)finalArgs.add(hit.get("version_id"));
            var live=db.queryForList("SELECT version_id FROM ("+eligible+") live WHERE version_id IN ("+
                String.join(",",Collections.nCopies(items.size(),"?"))+")",UUID.class,finalArgs.toArray());
            items.removeIf(r->!live.contains(r.get("version_id")));
        }
        verify(secret,source);
        for(var item:items){
            for(String field:List.of("keywords","public_text","search_vector")) item.remove(field);
        }
        return Map.of("items",items,"more",hits.size()>from+12,"outcome",outcome,
            "required",source==null?0:source.required().size(),
            "noOffice",source!=null && source.required().stream().anyMatch(JobFilters::noOffice));
    }

    private void rank(String query,List<Map<String,Object>> hits) {
        var top=hits.subList(0,Math.min(hits.size(),15));
        var passages=top.stream().map(row->{
            String text=row.get("title")+" "+row.get("position")+" "+Objects.toString(row.get("evidence"),"")+" "+row.get("mandatory");
            return text.substring(0,text.offsetByCodePoints(0,Math.min(1100,text.codePointCount(0,text.length()))));
        }).toList();
        var scores=models.scores(query,passages);
        var byId=new HashMap<Object,Double>();
        for(int i=0;i<scores.size();i++)byId.put(top.get(i).get("id"),scores.get(i));
        top.sort(Comparator.comparingDouble((Map<String,Object> row)->byId.get(row.get("id"))).reversed());
    }
}
