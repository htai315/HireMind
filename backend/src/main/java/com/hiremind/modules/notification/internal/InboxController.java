package com.hiremind.modules.notification.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import static org.springframework.http.HttpStatus.*;

@RestController
@EnableScheduling
@Profile("!worker")
@RequestMapping("/api/v1/notifications")
class InboxController {
    private final JdbcTemplate db;
    private final WorkIdentity identity;
    private final Map<SseEmitter,Runnable> streams=new ConcurrentHashMap<>();
    InboxController(JdbcTemplate db,WorkIdentity identity){this.db=db;this.identity=identity;}

    private Actor viewer(String secret){
        var a=identity.actor(secret);
        if(!Set.of("CANDIDATE","RECRUITER").contains(a.role()))throw new ResponseStatusException(FORBIDDEN);
        return a;
    }
    @GetMapping
    Map<String,Object> list(@CookieValue(value="HM_SESSION",defaultValue="") String secret,
                          @RequestParam(defaultValue="0") long before){
        var a=viewer(secret);
        var rows=db.queryForList("""
            SELECT id,application_id,closed,created_at,read_at,event_type,slot_id,hours_before
            FROM visible_notifications WHERE user_id=? AND role=? AND (?=0 OR id<?)
            ORDER BY id DESC LIMIT 31
            """,a.id(),a.role(),before,before);
        for(var row:rows)row.put("label",NotificationText.label((String)row.remove("event_type")));
        var data=db.queryForMap("""
            SELECT coalesce(max(id),0) AS latest,count(*) FILTER(WHERE read_at IS NULL) AS unread
            FROM visible_notifications WHERE user_id=? AND role=?
            """,a.id(),a.role());
        data.put("items",rows.stream().limit(30).toList());
        data.put("more",rows.size()>30);
        data.put("role",a.role());
        data.put("email",db.queryForObject("""
            SELECT coalesce((SELECT email_enabled FROM notification_settings WHERE user_id=? AND role=?),true)
            """,Boolean.class,a.id(),a.role()));
        return data;
    }

    record Read(Long id,Long through) {}
    record Preferences(Boolean email) {}
    @PostMapping("/read")
    @ResponseStatus(NO_CONTENT)
    void read(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@RequestBody Read input){
        var a=viewer(secret);
        if((input.id()==null)==(input.through()==null))throw new ResponseStatusException(BAD_REQUEST);
        db.update("""
            UPDATE notifications SET read_at=clock_timestamp()
            WHERE read_at IS NULL AND id IN (SELECT id FROM visible_notifications WHERE user_id=? AND role=? AND id
            """+(input.id()!=null?"=?)":"<=?)"),a.id(),a.role(),input.id()!=null?input.id():input.through());
    }
    @PostMapping("/settings")
    @ResponseStatus(NO_CONTENT)
    void settings(@CookieValue(value="HM_SESSION",defaultValue="") String secret,@RequestBody Preferences input){
        var a=viewer(secret);
        if(input.email()==null)throw new ResponseStatusException(BAD_REQUEST);
        db.update("""
            INSERT INTO notification_settings(user_id,role,email_enabled) VALUES (?,?,?)
            ON CONFLICT(user_id,role) DO UPDATE SET email_enabled=excluded.email_enabled
            """,a.id(),a.role(),input.email());
    }

    // SSE carries only invalidation signals. Reconnects always fetch an authorized snapshot.
    @GetMapping(value="/stream",produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@CookieValue(value="HM_SESSION",defaultValue="") String secret) throws IOException {
        Actor a=viewer(secret);
        var stream=new SseEmitter(55000L);
        Runnable remove=()->streams.remove(stream);
        stream.onCompletion(remove);
        stream.onTimeout(remove);
        stream.onError(e->remove.run());
        stream.send(SseEmitter.event().name("refresh").data("ready"));
        streams.put(stream,new Runnable(){
            String last="";
            @Override public void run(){
                try{
                    if(!a.equals(identity.actor(secret))){
                        stream.send(SseEmitter.event().name("session").data("changed"));
                        remove.run();stream.complete();return;
                    }
                    var next=db.queryForObject("""
                        SELECT concat(max(id),':',count(*),':',count(read_at)) FROM visible_notifications
                        WHERE user_id=? AND role=?
                        """,String.class,a.id(),a.role());
                    if(!Objects.equals(last,next))stream.send(SseEmitter.event().name("refresh").data("changed"));
                    else stream.send(SseEmitter.event().comment("keep-alive"));
                    last=next;
                }catch(Exception ended){remove.run();stream.complete();}
            }
        });
        return stream;
    }
    @Scheduled(fixedDelay=2500)
    void refresh(){streams.values().forEach(Runnable::run);}
}
