package com.hiremind.modules.auth.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import static com.hiremind.modules.auth.internal.AuthPolicy.*;

@Component
@Profile("!worker")
class GoogleLogin {
    record Identity(String subject,String email,String name) {}
    record Start(String url,String browser) {}
    record Flow(String state,String nonce,String verifier,String role,String session,boolean link,Instant expires) {}
    record Tokens(String id_token) {}
    private final Map<String,Flow> flows = new HashMap<>();
    private final String client;
    private final String secret;
    private final String redirect;
    private final JwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();

    GoogleLogin(AuthPolicy policy, @Value("${GOOGLE_CLIENT_ID:}") String client,
                @Value("${GOOGLE_CLIENT_SECRET:}") String secret) {
        this.client=client;
        this.secret=secret;
        this.redirect=policy.origin + "/api/v1/auth/google/callback";
    }

    boolean enabled() { return !client.isBlank() && !secret.isBlank(); }

    synchronized Start start(String role,String session,boolean link) {
        if (!enabled()) throw new Failure(503,"GOOGLE_DISABLED","Chưa cấu hình đăng nhập Google.");
        flows.values().removeIf(flow -> !flow.expires().isAfter(Instant.now()));
        if (flows.size()>=2000) throw new Failure(429,"RATE","Vui lòng thử lại sau.");
        String browser=token();
        var flow=new Flow(token(),token(),token(),role,hash(session),link,Instant.now().plusSeconds(300));
        flows.put(hash(browser),flow);
        String url=UriComponentsBuilder.fromUriString("https://accounts.google.com/o/oauth2/v2/auth")
            .queryParam("client_id",client).queryParam("redirect_uri",redirect)
            .queryParam("response_type","code").queryParam("scope","openid email profile")
            .queryParam("state",flow.state()).queryParam("nonce",flow.nonce())
            .queryParam("code_challenge",hash(flow.verifier())).queryParam("code_challenge_method","S256")
            .queryParam("prompt","select_account").build().encode().toUriString();
        return new Start(url,browser);
    }

    synchronized Flow consume(String browser,String state,String session) {
        Flow flow=flows.remove(hash(browser));
        if (flow==null || !flow.expires().isAfter(Instant.now()) || !flow.state().equals(state)
                || !flow.session().equals(hash(session))) throw invalidToken();
        return flow;
    }

    Identity exchange(Flow flow,String code) {
        var form = new LinkedMultiValueMap<String,String>();
        form.set("client_id",client);
        form.set("client_secret",secret);
        form.set("code",code);
        form.set("code_verifier",flow.verifier());
        form.set("grant_type","authorization_code");
        form.set("redirect_uri",redirect);
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(4000);
        factory.setReadTimeout(6000);
        var tokens=RestClient.builder().requestFactory(factory).build().post()
            .uri("https://oauth2.googleapis.com/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form).retrieve().body(Tokens.class);
        if (tokens==null || tokens.id_token()==null) throw invalidToken();
        return validate(decoder.decode(tokens.id_token()),flow.nonce());
    }

    Identity validate(Jwt jwt,String nonce) {
        String issuer=jwt.getClaimAsString("iss");
        if (issuer==null || !Set.of("https://accounts.google.com","accounts.google.com").contains(issuer)
                || jwt.getAudience()==null || !jwt.getAudience().contains(client)
                || ((jwt.hasClaim("azp") || jwt.getAudience().size()>1) && !client.equals(jwt.getClaimAsString("azp")))
                || jwt.getExpiresAt()==null || !jwt.getExpiresAt().isAfter(Instant.now())
                || jwt.getIssuedAt()==null || jwt.getIssuedAt().isAfter(Instant.now().plusSeconds(60))
                || jwt.getSubject()==null || jwt.getSubject().isBlank()
                || !nonce.equals(jwt.getClaimAsString("nonce"))
                || !Boolean.TRUE.equals(jwt.getClaim("email_verified"))) throw invalidToken();
        String address=email(jwt.getClaimAsString("email"));
        String name=jwt.getClaimAsString("name");
        return new Identity(jwt.getSubject(),address,name==null || name.isBlank() || name.length()>100 ? address : name);
    }
}
