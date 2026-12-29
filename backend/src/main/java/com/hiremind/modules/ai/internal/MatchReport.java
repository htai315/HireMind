package com.hiremind.modules.ai.internal;

import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class MatchReport {
    private final JdbcTemplate db;
    MatchReport(JdbcTemplate db){this.db=db;}

    record Evidence(int chunk,String section,Integer page,String text) {}
    record Finding(String term,String status,Evidence source) {}
    record Criterion(UUID id,String wording,String importance,int needed,int found,List<Finding> evidence) {}
    private record Leaf(UUID id,UUID root,String title,String importance,int needed,String wording,String aliases,UUID concept) {}

    private static final Pattern USAGE=Pattern.compile(
        "(?iu)\\b(xây dựng|phát triển|triển khai|sử dụng|dùng|tích hợp|built|developed|implemented|using|used)\\b");
    private static final Pattern UNCERTAIN=Pattern.compile(
        "(?iu)\\b(chưa|không|học thêm|dự định|mong muốn|not|never|without|no|learning)\\b");

    private static Pattern exact(String term) {
        return Pattern.compile("(?iu)(?<![\\p{L}\\p{N}_])"+Pattern.quote(term)+"(?![\\p{L}\\p{N}_+#])");
    }

    static Finding choose(String term,String aliases,List<Evidence> ranked,boolean incomplete) {
        Pattern direct=exact(term);
        var names=Arrays.stream(aliases.split("\n")).filter(s->!s.isBlank()).map(MatchReport::exact).toList();
        String first=term.split("\\s+")[0];
        Pattern partial=first.length()>=3 && !first.equals(term)?exact(first):null;
        Evidence mention=null,related=null;
        for(Evidence e:ranked) {
            String text=e.text();
            if(!direct.matcher(text).find() && names.stream().noneMatch(n->n.matcher(text).find())) {
                if(related==null && partial!=null && partial.matcher(text).find()) related=e;
                continue;
            }
            if(UNCERTAIN.matcher(text).find()) {
                if(related==null) related=e;
                continue;
            }
            String section=e.section().toLowerCase(Locale.ROOT);
            boolean goal=section.contains("mục tiêu") || section.contains("objective");
            if(!goal && USAGE.matcher(text).find()) return new Finding(term,"USED",e);
            if(mention==null || section.contains("kỹ năng") || section.contains("skills")) mention=e;
        }
        if(mention!=null) return new Finding(term,"MENTION",mention);
        if(incomplete) return new Finding(term,"UNREADABLE",null);
        if(related!=null) return new Finding(term,"CLARIFY",related);
        return new Finding(term,"NO_EVIDENCE",null);
    }

    List<Criterion> criteria(UUID task,boolean incomplete) {
        var leaves=db.query("""
            SELECT l.id,coalesce(p.id,l.id),coalesce(p.wording,l.wording),l.importance,coalesce(p.min_count,1),
                 l.wording,coalesce((SELECT s.normalized_name||E'\\n'||string_agg(a.alias_norm,E'\\n') FROM skill_aliases a
                    JOIN skills s ON s.id=a.skill_id AND s.state='APPROVED'
                    WHERE a.skill_id=l.skill_id AND a.retired_at IS NULL GROUP BY s.normalized_name),''),coalesce(l.skill_id,l.id)
            FROM active_matches m JOIN requirements l ON l.job_version_id=m.job_version_id
            LEFT JOIN requirements p ON p.id=l.parent_id
            WHERE m.id=? AND m.state='SUCCEEDED' AND m.model_key=? AND l.kind='LEAF'
            ORDER BY l.importance DESC,coalesce(p.position,l.position),l.position,l.id
            """,(r,n)->new Leaf(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getString(4),
                r.getInt(5),r.getString(6),r.getString(7),r.getObject(8,UUID.class)),task,MatchWorker.MODEL);
        Map<UUID,List<Leaf>> groups=new LinkedHashMap<>();
        for(var leaf:leaves) groups.computeIfAbsent(leaf.root(),id->new ArrayList<>()).add(leaf);
        var results=new ArrayList<Criterion>();
        for(var group:groups.values()) {
            var findings=new ArrayList<Finding>();
            Set<UUID> concepts=new HashSet<>();
            for(var leaf:group) {
                // Exact scoped cosine order, with lexical verification across the complete
                // candidate set. A nearest neighbour alone never establishes a skill.
                var ranked=db.query("""
                    SELECT c.chunk_no,c.section_key,c.page_no,c.body FROM match_passages q
                    JOIN match_passages c ON c.task_id=q.task_id AND c.requirement_id IS NULL
                    JOIN active_matches a ON a.id=q.task_id
                    WHERE q.task_id=? AND q.requirement_id=? AND a.model_key=? AND a.state='SUCCEEDED'
                      AND ((a.vector_ready AND c.model_key=a.model_key AND q.model_key=a.model_key)
                           OR (NOT a.vector_ready AND c.model_key IS NULL AND q.model_key IS NULL))
                    ORDER BY c.embedding <=> q.embedding,c.chunk_no
                    """,(r,n)->new Evidence(r.getInt(1),r.getString(2),r.getObject(3,Integer.class),r.getString(4)),
                    task,leaf.id(),MatchWorker.MODEL);
                var finding=choose(leaf.wording(),leaf.aliases(),ranked,incomplete);
                findings.add(finding);
                if(Set.of("MENTION","USED").contains(finding.status())) concepts.add(leaf.concept());
            }
            var root=group.get(0);
            results.add(new Criterion(root.root(),root.title(),root.importance(),root.needed(),concepts.size(),findings));
        }
        return results;
    }
}
