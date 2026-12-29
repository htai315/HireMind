package com.hiremind.modules.job.internal;

import java.util.*;
import java.util.regex.Pattern;

final class JobFilters {
    private JobFilters() {}

    static void append(StringBuilder sql,List<Object> args,Map<String,String> params,long minimum) {
        for (String field:List.of("work_mode","employment","level","position","office","allowed","skill","location","company")) {
            String value=params.getOrDefault(field,"").strip();
            if (value.isEmpty()) continue;
            String col=switch(field) {
                case "location" -> "j.office || ' ' || j.allowed";
                case "skill" -> "j.mandatory || ' ' || j.preferred";
                default -> "j."+field;
            };
            if (Set.of("employment","work_mode","level").contains(field))
                sql.append(" AND j.").append(field).append("=?");
            else if (field.equals("skill"))
                sql.append(" AND unaccent(lower("+col+")) ~ ('(^|[^[:alnum:]#+])' || unaccent(lower(?)) || '($|[^[:alnum:]#+])')");
            else sql.append(" AND strpos(unaccent(lower("+col+")),unaccent(lower(?)))>0");
            args.add(field.equals("skill")?literal(value):value);
        }
        if ("true".equals(params.get("noOffice"))) sql.append(" AND j.work_mode='REMOTE' AND j.onsite_frequency='NONE'");
        if (minimum>0) {
            String period=params.getOrDefault("period","MONTH"),basis=params.getOrDefault("basis","GROSS");
            JobDraft.valid(Set.of("MONTH","HOUR","PROJECT").contains(period) && Set.of("GROSS","NET").contains(basis),
                "Chọn chu kỳ và cơ sở lương.");
            sql.append(" AND j.period=? AND ((j.basis=? AND j.floor_vnd>=?)");
            args.add(period);args.add(basis);args.add(minimum);
            if ("true".equals(params.get("uncertain"))) {
                sql.append(" OR ((j.basis IS NULL OR (j.basis=? AND j.floor_vnd IS NULL)) AND (j.ceiling_vnd IS NULL OR j.ceiling_vnd>=?))");
                args.add(basis);args.add(minimum);
            }
            sql.append(")");
        }
    }

    private static final Pattern PAY=Pattern.compile(
        "(?iu)^([1-9][0-9]{0,11})\\s*(triệu|tr)?\\s*(?:vnd|đ)?\\s*(gross|net)\\s*/\\s*(tháng|giờ|dự án|month|hour|project)$");

    static boolean noOffice(DiscoveryController.Preference pref) {
        return pref.kind().equals("FREQUENCY") && Set.of("none","không đến văn phòng")
            .contains(pref.value().strip().toLowerCase(Locale.ROOT));
    }

    static void required(StringBuilder sql,List<Object> args,List<DiscoveryController.Preference> preferences) {
        for(var pref:preferences) {
            String value=pref.value().strip();
            switch(pref.kind()){
                case "SALARY" -> {
                    var pay=PAY.matcher(value);
                    JobDraft.valid(pay.matches(),"Ghi rõ mức lương bắt buộc trong hồ sơ, ví dụ 12 triệu VND gross/tháng.");
                    long min=Long.parseLong(pay.group(1))*(pay.group(2)==null?1L:1000000L);
                    String period=switch(pay.group(4).toLowerCase(Locale.ROOT)) {
                        case "tháng","month" -> "MONTH";
                        case "giờ","hour" -> "HOUR";
                        default -> "PROJECT";
                    };
                    append(sql,args,Map.of("period",period,"basis",pay.group(3).toUpperCase(Locale.ROOT)),min);
                }
                case "MODE" -> {
                    String mode=switch(value.toLowerCase(Locale.ROOT)) {
                        case "từ xa","remote" -> "REMOTE";
                        case "kết hợp","hybrid" -> "HYBRID";
                        case "tại văn phòng","onsite" -> "ONSITE";
                        default -> "";
                    };
                    JobDraft.valid(!mode.isEmpty(),"Kiểm tra hình thức bắt buộc trong hồ sơ. Chọn Remote, Hybrid hoặc Onsite.");
                    append(sql,args,Map.of("work_mode",mode),0);
                }
                case "LOCATION","SKILL","POSITION" -> append(sql,args,Map.of(pref.kind().toLowerCase(Locale.ROOT),value),0);
                case "FREQUENCY" -> {
                    if(noOffice(pref))
                        append(sql,args,Map.of("noOffice","true"),0);
                    else {sql.append(" AND j.onsite_frequency=upper(?)");args.add(value);}
                }
                case "TIMEZONE" -> {sql.append(" AND lower(j.timezone)=lower(?)");args.add(value);}
                default -> JobDraft.valid(false,"Kiểm tra điều kiện bắt buộc trong hồ sơ.");
            }
        }
    }

    private static String literal(String value) {
        var out=new StringBuilder();
        for (char ch:value.toCharArray()) {
            if ("\\.^$|?*+()[]{}".indexOf(ch)>=0) out.append('\\');
            out.append(ch);
        }
        return out.toString();
    }

}
