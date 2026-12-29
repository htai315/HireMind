package com.hiremind.modules.job.internal;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT;

record JobDraft(String title,String position,String level,String employment,String experience,Integer headcount,
                Instant proposed_end,String work_mode,String office,String allowed,String onsite_frequency,
                String timezone,boolean relocation,boolean flexible,String kind,String basis,String period,
                Long floor_vnd,Long ceiling_vnd,String description,String mandatory,String preferred,
                String benefits,String process) {

    static void valid(boolean ok,String reason) {
        if (!ok) throw new ResponseStatusException(UNPROCESSABLE_CONTENT,reason);
    }

    private static boolean oneOf(String value,String... choices) {
        return value!=null && List.of(choices).contains(value);
    }

    private static void required(String field,int size,String label) {
        valid(field!=null && !field.isBlank() && field.length()<=size,"Kiểm tra "+label+" (tối đa "+size+" ký tự).");
    }

    private static String text(String s) {return s==null?"":s.strip();}

    void validate(Instant end) {
        required(title,160,"tiêu đề");
        required(position,100,"vị trí");
        required(level,60,"cấp bậc");
        required(experience,200,"kinh nghiệm");
        required(description,5000,"mô tả");
        required(mandatory,2000,"yêu cầu bắt buộc");
        valid(text(preferred).length()<=2000 && text(process).length()<=1000 && text(benefits).length()<=1000,
            "Rút ngắn yêu cầu ưu tiên, quy trình hoặc phúc lợi.");
        valid(oneOf(employment,"FULL_TIME","PART_TIME","INTERN","CONTRACT"),"Chọn loại việc.");
        valid(headcount!=null && headcount>0 && headcount<=10000,"Số lượng từ 1 đến 10.000.");
        valid(end!=null && end.isAfter(Instant.now()),"Hạn nhận phải ở tương lai. Tin hết hạn cần duyệt gia hạn.");
        valid(oneOf(work_mode,"ONSITE","HYBRID","REMOTE"),"Chọn hình thức làm việc.");
        required(timezone,80,"múi giờ");
        required(onsite_frequency,100,"lịch hiện diện");
        if (!"REMOTE".equals(work_mode) || !"NONE".equals(onsite_frequency)) required(office,500,"địa điểm văn phòng");
        if (!"ONSITE".equals(work_mode)) required(allowed,500,"khu vực được phép làm từ xa");
        valid("REMOTE".equals(work_mode) || !"NONE".equals(onsite_frequency),"Cần lịch đến văn phòng.");
        valid(oneOf(period,"MONTH","HOUR","PROJECT") && (basis==null || oneOf(basis,"GROSS","NET")),"Kiểm tra chu kỳ và cơ sở lương.");
        valid(oneOf(kind,"NEGOTIABLE","FIXED","RANGE","MINIMUM","MAXIMUM"),"Chọn cách công bố lương.");
        boolean lower=oneOf(kind,"FIXED","MINIMUM","RANGE"),upper=oneOf(kind,"MAXIMUM","RANGE");
        valid((lower?amount(floor_vnd):floor_vnd==null) && (upper?amount(ceiling_vnd):ceiling_vnd==null)
            && (!lower || !upper || floor_vnd<=ceiling_vnd),"Kiểm tra sàn và trần lương theo VND.");
    }

    private boolean amount(Long v) {return v!=null && v>0 && v<=9999999999999L;}

    UUID submit(JdbcTemplate db,UUID job,Instant end) {
        validate(end);
        UUID version=db.queryForObject("""
            INSERT INTO job_versions(job_id,version_no,title,position,level,employment,experience,headcount,proposed_end,
                work_mode,onsite_frequency,timezone,relocation,flexible,description,benefits,process)
            SELECT ?,coalesce(max(version_no),0)+1,?,?,?,?,?,?,?,?,?,?,?,?,?,?,? FROM job_versions WHERE job_id=? RETURNING id
            """,UUID.class,job,title.strip(),position.strip(),level.strip(),employment,experience.strip(),headcount,
            java.sql.Timestamp.from(end),work_mode,onsite_frequency.strip(),timezone.strip(),relocation,flexible,
            description.strip(),text(benefits),text(process),job);
        db.update("INSERT INTO job_salaries VALUES (?,?,?,?,?,?)",version,kind,basis,period,floor_vnd,ceiling_vnd);
        locations(db,version,"OFFICE",office);
        locations(db,version,"ALLOWED",allowed);
        var used=new HashSet<String>();
        conditions(db,version,"REQUIRED",mandatory,used);
        conditions(db,version,"PREFERRED",preferred,used);
        return version;
    }

    private void locations(JdbcTemplate db,UUID version,String type,String value) {
        if (text(value).isEmpty()) return;
        int i=0;
        for (String place:value.split(",",-1)) {
            required(place,120,"từng địa điểm");
            valid(++i<=12,"Tối đa 12 khu vực mỗi loại.");
            db.update("INSERT INTO job_locations VALUES (?,?,?,?)",version,type,place.strip(),i);
        }
    }

    // Each line is one criterion. "A | B" is an alternative, "2: A | B | C" requires two.
    private void conditions(JdbcTemplate db,UUID version,String importance,String value,Set<String> used) {
        int pos=0;
        for (String raw:text(value).lines().toList()) {
            String line=raw.strip();
            if (line.isEmpty()) continue;
            required(line,300,"từng yêu cầu");
            valid(used.add(line.toLowerCase(Locale.ROOT)) && used.size()<=40,"Tối đa 40 yêu cầu, không lặp lại cùng một dòng.");
            UUID parent=null;
            String[] choices=line.split("\\|",-1);
            int order=++pos;
            if (choices.length>1) {
                int n=1;
                if (choices[0].matches("\\d{1,2}:.*")) {
                    int colon=choices[0].indexOf(':');
                    n=Integer.parseInt(choices[0].substring(0,colon));
                    choices[0]=choices[0].substring(colon+1);
                }
                valid(n>=1 && n<=choices.length && choices.length<=10,"Kiểm tra số lựa chọn trong nhóm yêu cầu.");
                String type=n==1?"ANY_OF":n==choices.length?"ALL_OF":"AT_LEAST_N";
                parent=db.queryForObject("""
                    INSERT INTO requirements(job_version_id,kind,importance,min_count,wording,position)
                    VALUES (?,?,?,?,?,?) RETURNING id
                    """,UUID.class,version,type,importance,n,line,order);
            }
            var distinct=new HashSet<String>();
            for (String choice:choices) {
                String term=choice.strip().toLowerCase(Locale.ROOT);
                valid(!term.isBlank() && distinct.add(term),"Lựa chọn trong một nhóm phải khác nhau và có nội dung.");
                db.update("""
                    INSERT INTO requirements(job_version_id,parent_id,kind,importance,wording,position,skill_id)
                    VALUES (?,?,'LEAF',?,?,?,(SELECT s.id FROM skills s LEFT JOIN skill_aliases a
                        ON a.skill_id=s.id AND a.retired_at IS NULL WHERE s.state='APPROVED'
                        AND (s.normalized_name=? OR a.alias_norm=?) ORDER BY s.id LIMIT 1))
                    """,version,parent,importance,choice.strip(),order++,term,term);
            }
        }
    }
}
