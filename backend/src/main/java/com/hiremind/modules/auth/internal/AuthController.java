package com.hiremind.modules.auth.internal;

import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import static com.hiremind.modules.auth.internal.AuthPolicy.*;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/auth")
class AuthController {
    private final AuthPolicy policy;
    private final AuthStore store;
    private final AuthMail mail;
    private final AuthBoundary boundary;
    private final GoogleLogin google;
    private final Pbkdf2PasswordEncoder passwords = new Pbkdf2PasswordEncoder("",16,600000,
        Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
    private final String dummy = passwords.encode(token());

    AuthController(AuthPolicy policy,AuthStore store,AuthMail mail,AuthBoundary boundary,GoogleLogin google) {
        this.policy=policy;
        this.store=store;
        this.mail=mail;
        this.boundary=boundary;
        this.google=google;
    }

    record Address(String email) {}
    @PostMapping("/recruiter")
    void enrollRecruiter(@CookieValue(value=SESSION,required=false) String secret) {
        store.enrollRecruiter(secret);
    }
    record Login(String email,String password) {}
    record Finish(String token,String password,String displayName,String role) {}
    record Role(String role) {}
    record GoogleRequest(String role, Boolean link, String password) {}

    @ExceptionHandler(Failure.class)
    ResponseEntity<?> error(Failure failure) {
        UUID trace=UUID.randomUUID();
        LoggerFactory.getLogger(getClass()).info("auth.rejected code={} trace={}",failure.code,trace);
        return ResponseEntity.status(failure.status).body(Map.of("code",failure.code,"message",failure.getMessage(),"trace",trace));
    }

    private void limit(String key,int max) {
        if (!boundary.allowed(key,max)) throw new Failure(429,"RATE","Quá nhiều yêu cầu. Hãy thử lại sau một phút.");
    }

    @PostMapping({"/register","/forgot"})
    ResponseEntity<Void> request(@RequestBody Address body,jakarta.servlet.http.HttpServletRequest req) {
        String purpose=req.getServletPath().endsWith("/register") ? "SIGNUP" : "RESET";
        String address=email(body.email());
        limit(purpose+hash(address),4);
        String secret=store.request(address,purpose);
        if (secret!=null) mail.deliver(address,purpose,secret);
        return ResponseEntity.accepted().build();
    }

    @PostMapping({"/verify","/reset"})
    void finish(@RequestBody Finish body,jakarta.servlet.http.HttpServletRequest req) {
        boolean signup=req.getServletPath().endsWith("/verify");
        if (body.token()==null || !body.token().matches("[A-Za-z0-9_-]{43}")) throw invalidToken();
        limit("finish"+hash(body.token()),6);
        String name=body.displayName()==null ? "" : body.displayName().strip();
        if (signup) {
            publicRole(body.role());
            if (name.isEmpty() || name.length()>100 || name.codePoints().anyMatch(Character::isISOControl))
                throw new Failure(422,"NAME","Tên hiển thị cần có từ 1 đến 100 ký tự.");
        }
        if (body.password()==null || body.password().isBlank() || body.password().length()<12 || body.password().length()>128)
            throw new Failure(422,"PASSWORD","Mật khẩu cần có từ 12 đến 128 ký tự.");
        store.finish(signup ? "SIGNUP" : "RESET",body.token(),passwords.encode(body.password()),name,body.role());
    }

    private AuthStore.Local authenticate(String address,String password) {
        limit("login"+hash(address),8);
        var local=store.local(address);
        if (password==null || password.length()>128 || !passwords.matches(password,local==null ? dummy : local.hash()) || local==null)
            throw new Failure(401,"LOGIN","Email hoặc mật khẩu không đúng, hoặc tài khoản chưa sẵn sàng.");
        return local;
    }

    private void session(HttpServletResponse res,String secret) {
        res.addHeader("Set-Cookie",policy.cookie(SESSION,secret,secret.isEmpty() ? Duration.ZERO : SESSION_LIFE));
    }

    @PostMapping("/login")
    void login(@RequestBody Login body,@CookieValue(name=SESSION,defaultValue="") String previous,
               HttpServletResponse res) {
        String address=email(body.email());
        session(res,store.login(authenticate(address,body.password()),address,previous));
    }

    @GetMapping("/me")
    AuthStore.Account me(@CookieValue(name=SESSION,defaultValue="") String secret) {
        return store.account(secret);
    }

    @PostMapping("/switch")
    void change(@RequestBody Role body,@CookieValue(name=SESSION,defaultValue="") String secret,HttpServletResponse res) {
        session(res,store.switchRole(secret,body.role()));
    }

    @PostMapping("/logout")
    void logout(@CookieValue(name=SESSION,defaultValue="") String secret,HttpServletResponse res) {
        store.logout(secret);
        session(res,"");
    }

    @GetMapping("/options")
    Map<String,Boolean> options() { return Map.of("google",google.enabled()); }

    @PostMapping("/google/start")
    Map<String,String> start(@RequestBody GoogleRequest body,@CookieValue(name=SESSION,defaultValue="") String secret,
                              HttpServletResponse res) {
        boolean link = Boolean.TRUE.equals(body.link());
        if (link) {
            var account=store.account(secret);
            if (!authenticate(account.email(),body.password()).user().equals(account.id())) throw expired();
        } else publicRole(body.role());
        var start=google.start(body.role(),secret,link);
        res.addHeader("Set-Cookie",policy.cookie("HM_GOOGLE",start.browser(),Duration.ofMinutes(5)));
        return Map.of("url",start.url());
    }

    @GetMapping("/google/callback")
    void callback(@RequestParam(defaultValue="") String state,@RequestParam(defaultValue="") String code,
                  @CookieValue(name="HM_GOOGLE",defaultValue="") String browser,
                  @CookieValue(name=SESSION,defaultValue="") String secret,HttpServletResponse res) {
        res.addHeader("Set-Cookie",policy.cookie("HM_GOOGLE","",Duration.ZERO));
        String target="/account/";
        try {
            var flow=google.consume(browser,state,secret);
            if (code.isBlank()) throw invalidToken();
            var identity=google.exchange(flow,code);
            session(res,store.google(identity,flow.role(),secret,flow.link()));
        } catch (Failure failure) {
            target+=failure.code.equals("EXISTING") ? "?google=existing" : "?google=failed";
        } catch (DuplicateKeyException conflict) {
            target+="?google=failed";
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(getClass()).warn("auth.google.failed type={}",e.getClass().getSimpleName());
            target+="?google=failed";
        }
        res.setStatus(303);
        res.setHeader("Location",target);
    }
}
