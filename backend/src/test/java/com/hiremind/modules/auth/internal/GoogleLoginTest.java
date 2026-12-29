package com.hiremind.modules.auth.internal;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.util.UriComponentsBuilder;
import static org.assertj.core.api.Assertions.*;

class GoogleLoginTest {
    private final AuthPolicy policy = new AuthPolicy("https://hiremind.example.test");
    private final GoogleLogin google = new GoogleLogin(policy,"test-client","fixture-only");

    private Jwt.Builder claims() {
        return Jwt.withTokenValue("fixture").header("alg","RS256").subject("subject-one")
            .issuer("https://accounts.google.com").audience(List.of("test-client")).issuedAt(Instant.now().minusSeconds(90))
            .expiresAt(Instant.now().plusSeconds(60)).claim("nonce","nonce").claim("email","An@Example.test")
            .claim("email_verified",true);
    }

    @Test void validatesClaimsAfterSignatureVerification() {
        assertThat(google.validate(claims().build(),"nonce").email()).isEqualTo("an@example.test");
        for (var bad : List.of(claims().issuer("https://other.test"), claims().audience(List.of("wrong")),
                claims().claim("email_verified",false), claims().claim("nonce","changed"),
                claims().claim("azp","different"), claims().expiresAt(Instant.now().minusSeconds(1)))) {
            assertThatThrownBy(() -> google.validate(bad.build(),"nonce")).isInstanceOf(AuthPolicy.Failure.class);
        }
    }

    @Test void stateIsSingleUseAndBoundToTheInitiatingSessionAndBrowser() {
        var start=google.start("CANDIDATE","first",false);
        var params=UriComponentsBuilder.fromUriString(start.url()).build().getQueryParams();
        String state=params.getFirst("state");
        assertThat(start.url()).startsWith("https://accounts.google.com/").doesNotContain("fixture-only");
        assertThatThrownBy(()->google.consume("different",state,"first")).isInstanceOf(AuthPolicy.Failure.class);
        var flow=google.consume(start.browser(),state,"first");
        assertThat(params.getFirst("code_challenge")).isEqualTo(AuthPolicy.hash(flow.verifier()));
        assertThat(params.getFirst("nonce")).isEqualTo(flow.nonce());
        assertThatThrownBy(()->google.consume(start.browser(),state,"first")).isInstanceOf(AuthPolicy.Failure.class);
        var another=google.start("CANDIDATE","first",true);
        var otherState=UriComponentsBuilder.fromUriString(another.url()).build().getQueryParams().getFirst("state");
        assertThatThrownBy(()->google.consume(another.browser(),otherState,"second")).isInstanceOf(AuthPolicy.Failure.class);
        assertThat(policy.cookie("HM_SESSION","sample",AuthPolicy.SESSION_LIFE)).contains("HttpOnly","Secure","SameSite=Lax");
    }
}
