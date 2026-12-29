package com.hiremind.modules.auth.internal;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"GOOGLE_CLIENT_ID=fixture","GOOGLE_CLIENT_SECRET=fixture","HM_ORIGIN=http://127.0.0.1:8080"})
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@Testcontainers
class AuthStoreTest {
    @Container
    static final PostgreSQLContainer db = new PostgreSQLContainer(DockerImageName.parse(
        "pgvector/pgvector:pg17@sha256:cf134a767f474095eeba57e0117be8e568e011a63f33fbf252f14c9b760f8e6f")
        .asCompatibleSubstituteFor("postgres"));

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",db::getJdbcUrl);
        registry.add("spring.datasource.username",db::getUsername);
        registry.add("spring.datasource.password",db::getPassword);
    }

    @Autowired AuthStore store;
    @Autowired JdbcTemplate jdbc;

    @Autowired org.springframework.test.web.servlet.MockMvc http;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean GoogleLogin google;

    @Test void redirectsOnceAndCreatesCookieOnlyAfterBoundGoogleCallback() throws Exception {
        org.mockito.Mockito.doReturn(new GoogleLogin.Identity("subject-redirect","redirect@example.test","Lan"))
            .when(google).exchange(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("provider-code"));
        var response=http.perform(post("/api/v1/auth/google/start")
                .header("Origin","http://127.0.0.1:8080").header("X-HM-Request","1")
                .contentType("application/json").content("{\"role\":\"RECRUITER\"}"))
            .andExpect(status().isOk()).andReturn().getResponse();
        var location=new tools.jackson.databind.ObjectMapper().readTree(response.getContentAsString()).get("url").asText();
        String state=org.springframework.web.util.UriComponentsBuilder.fromUriString(location).build().getQueryParams().getFirst("state");
        var browser=response.getCookie("HM_GOOGLE");
        var callback=http.perform(get("/api/v1/auth/google/callback").cookie(browser)
                .param("state",state).param("code","provider-code"))
            .andExpect(status().isSeeOther()).andExpect(header().string("Location","/account/"))
            .andReturn().getResponse();
        http.perform(get("/api/v1/auth/me").cookie(callback.getCookie("HM_SESSION")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.activeRole").value("RECRUITER"));
        http.perform(get("/api/v1/auth/google/callback").cookie(browser)
                .param("state",state).param("code","provider-code"))
            .andExpect(header().string("Location","/account/?google=failed"))
            .andExpect(cookie().doesNotExist("HM_SESSION"));
    }

    @Test void expiredLinksAndExpiredSessionsAreRejected() {
        String email="expired@example.test";
        String signup=store.request(email,"SIGNUP");
        jdbc.update("""
            UPDATE verification_tokens SET created_at=now()-interval '2 hours', expires_at=now()-interval '1 hour'
            WHERE target_email=?
            """,email);
        assertThatThrownBy(()->store.finish("SIGNUP",signup,"test","An","CANDIDATE"))
            .isInstanceOf(AuthPolicy.Failure.class);
        store.finish("SIGNUP",store.request(email,"SIGNUP"),"test","An","CANDIDATE");
        String session=store.login(store.local(email),email,"");
        jdbc.update("""
            UPDATE sessions SET created_at=now()-interval '2 hours',expires_at=now()-interval '1 hour' WHERE token_hash=?
            """, AuthPolicy.hash(session));
        assertThatThrownBy(()->store.account(session)).isInstanceOf(AuthPolicy.Failure.class);
    }

    @Test void googleRequiresExplicitLinkAndUsesStableSubject() {
        String email="link@example.test";
        store.finish("SIGNUP",store.request(email,"SIGNUP"),"fixture","An","CANDIDATE");
        var identity=new GoogleLogin.Identity("google-one",email,"An");
        assertThatThrownBy(()->store.google(identity,"RECRUITER","",false))
            .isInstanceOf(AuthPolicy.Failure.class).hasMessageContaining("hiện có");
        var local=store.local(email);
        var session=store.login(local,email,"");
        var linked=store.google(identity,null,session,true);
        assertThat(store.account(linked).id()).isEqualTo(local.user());
        assertThatThrownBy(()->store.account(session)).isInstanceOf(AuthPolicy.Failure.class);
        var changed=new GoogleLogin.Identity("google-one","new@example.test","New name");
        var account=store.account(store.google(changed,"RECRUITER","",false));
        assertThat(account.id()).isEqualTo(local.user());
        assertThat(account.roles()).containsExactly("CANDIDATE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email='new@example.test'",Integer.class)).isZero();
    }

    @Test void googleSignupAndGrantRevocation() {
        var identity=new GoogleLogin.Identity("google-two","recruiter@example.test","Lan");
        var session=store.google(identity,"RECRUITER","",false);
        var account=store.account(session);
        assertThat(account.activeRole()).isEqualTo("RECRUITER");
        assertThat(store.request(identity.email(),"RESET")).isNull();
        jdbc.update("UPDATE user_roles SET revoked_at=now() WHERE user_id=?",account.id());
        assertThatThrownBy(()->store.account(session)).isInstanceOf(AuthPolicy.Failure.class);
        assertThatThrownBy(()->store.google(identity,"CANDIDATE","",false)).isInstanceOf(AuthPolicy.Failure.class);
    }

    @Test void resetHasOneWinnerAndRevokesEverySession() throws Exception {
        String email="race@example.test";
        String signup=store.request(email,"SIGNUP");
        assertThatThrownBy(()->store.finish("RESET",signup,"fixture",null,null)).isInstanceOf(AuthPolicy.Failure.class);
        store.finish("SIGNUP",signup,"fixture","An","CANDIDATE");
        var local=store.local(email);
        String a=store.login(local,email,""), b=store.login(local,email,"");
        String reset=store.request(email,"RESET");
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        java.util.concurrent.Callable<Boolean> consume=()->{
            start.await();
            try { store.finish("RESET",reset,"changed",null,null); return true; }
            catch (AuthPolicy.Failure e) { assertThat(e.code).isEqualTo("TOKEN"); return false; }
        };
        try {
            var first=pool.submit(consume);
            var second=pool.submit(consume);
            start.countDown();
            assertThat(first.get()).isNotEqualTo(second.get());
        } finally { pool.shutdownNow(); }
        assertThatThrownBy(()->store.account(a)).isInstanceOf(AuthPolicy.Failure.class);
        assertThatThrownBy(()->store.account(b)).isInstanceOf(AuthPolicy.Failure.class);
        assertThatThrownBy(()->store.login(local,email,"")).isInstanceOf(AuthPolicy.Failure.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sessions WHERE token_hash IN (?,?)",Integer.class,a,b)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM verification_tokens WHERE token_hash=?",Integer.class,reset)).isZero();
    }
}
