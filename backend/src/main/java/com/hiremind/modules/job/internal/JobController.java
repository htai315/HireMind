package com.hiremind.modules.job.internal;

import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/jobs")
class JobController {
    private final JdbcTemplate db;
    private final JobDesk desk;

    private final JobSearch search;
    JobController(JdbcTemplate db,JobDesk desk,JobSearch search) {this.db=db;this.desk=desk;this.search=search;}

    @GetMapping("/manage")
    Map<String,Object> manage(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
                              @RequestParam(required=false) UUID id,@RequestParam(defaultValue="ALL") String filter,
                              @RequestParam(defaultValue="0") int page) {
        return desk.desk(secret,id,filter,page);
    }

    @PostMapping("/manage")
    Map<String,UUID> command(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
                             @RequestBody JobDesk.Command command) {
        return Map.of("id",desk.execute(secret,command));
    }

    @GetMapping("/{id}")
    Map<String,Object> get(@PathVariable UUID id) {
        var rows=db.queryForList("SELECT * FROM public_jobs WHERE id=?",id);
        if (!rows.isEmpty()) return rows.get(0);
        var states=db.queryForList("""
            SELECT effective FROM job_state WHERE id=? AND current_version_id IS NOT NULL AND eligible AND NOT restricted
            """,String.class,id);
        if (states.contains("EXPIRED")) throw new ResponseStatusException(GONE,"Tin đã hết hạn nhận hồ sơ.");
        throw new ResponseStatusException(NOT_FOUND,"Tin không còn hiển thị.");
    }

    @GetMapping
    Map<String,Object> search(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
                              @RequestParam Map<String,String> params) {
        return search.run(secret,params);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",e.getReason()));
    }
}
