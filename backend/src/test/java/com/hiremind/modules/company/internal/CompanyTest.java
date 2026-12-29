package com.hiremind.modules.company.internal;

import com.hiremind.modules.auth.api.WorkIdentity.Actor;
import com.hiremind.modules.company.internal.CompanyController.Decision;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
@SpringBootTest
class CompanyTest {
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

    @Autowired JdbcTemplate jdbc;
    @Autowired CompanyController controller;
    final UUID company=UUID.randomUUID();
    final UUID owner=UUID.randomUUID();
    final UUID successor=UUID.randomUUID();
    final Actor admin=new Actor(UUID.randomUUID(),"ADMIN");

    @BeforeEach void setup() {
        for (UUID user : new UUID[]{owner,successor,admin.id()}) {
            jdbc.update("""
                INSERT INTO users(id,email,display_name,email_verified_at,state) VALUES (?,?,'Fixture',now(),'ACTIVE')
                """,user,user+"@example.test");
            jdbc.update("INSERT INTO admin_permissions(user_id,permission) VALUES (?,'COMPANY_REVIEW')",user);
            jdbc.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code='ADMIN'",user);
            if (user.equals(admin.id())) continue;
            jdbc.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code='RECRUITER'",user);
            jdbc.update("INSERT INTO recruiter_profiles(id,user_id,work_email,verified_at) VALUES (?,?,?,now())",
                user,user,"work-"+user+"@example.test");
        }
        jdbc.update("INSERT INTO companies(id,name,legal_key,verification) VALUES (?,'First',?,'VERIFIED')",
            company,company.toString());
        jdbc.update("INSERT INTO memberships(id,company_id,recruiter_id,state) VALUES (?,?,?,'ACTIVE')",
            owner,company,owner);
    }

    UUID proposal() {
        UUID proposal=jdbc.queryForObject("""
            INSERT INTO company_verifications(company_id,submitted_by,legal_data)
            VALUES (?,?,jsonb_build_object('name','Second','key',?::text)) RETURNING id
            """,UUID.class,company,owner,company.toString());
        UUID file=jdbc.queryForObject("""
            INSERT INTO files(owner_id,object_key,media_type,byte_size,checksum,purpose,state)
            VALUES (?,?,'application/pdf',123,'fixture','VERIFICATION','READY') RETURNING id
            """,UUID.class,owner,proposal.toString());
        jdbc.update("INSERT INTO verification_documents(verification_id,file_id,label) VALUES (?,?,'fixture')",proposal,file);
        return proposal;
    }

    @Test void quarantinedDocumentPreventsApproval() {
        UUID id=proposal();
        jdbc.update("UPDATE files SET state='QUARANTINED' WHERE owner_id=?",owner);
        assertThatThrownBy(()->controller.decide(admin,new Decision(company,1L,"VERIFIED",id,"Checked")))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThat(name()).isEqualTo("First");
        assertThat(jdbc.queryForObject("SELECT state FROM company_verifications WHERE id=?",String.class,id))
            .isEqualTo("PENDING");
    }

    String name() {
        return jdbc.queryForObject("SELECT name FROM companies WHERE id=?",String.class,company);
    }

    @Test void independentReviewAndLegalChanges() {
        UUID proposal=proposal();
        var approve=new Decision(company,1L,"VERIFIED",proposal,"Verified");
        assertThatThrownBy(()->controller.decide(new Actor(owner,"ADMIN"),approve))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        assertThat(name()).isEqualTo("First");
        controller.decide(admin,new Decision(company,1L,"NEEDS_REVISION",proposal,"Missing proof"));
        assertThat(name()).isEqualTo("First");
        controller.decide(admin,new Decision(company,2L,"REJECTED",proposal(),"No authority"));
        assertThat(name()).isEqualTo("First");
        controller.decide(admin,new Decision(company,3L,"VERIFIED",proposal(),"Valid"));
        assertThat(name()).isEqualTo("Second");
        controller.decide(admin,new Decision(company,4L,"SUSPEND",null,"Hold"));
        assertThat(active()).isZero();
        controller.decide(admin,new Decision(company,5L,"RESTORE",null,"Resolved"));
        assertThat(active()).isOne();
    }

    int active() {
        return jdbc.queryForObject("SELECT count(*) FROM recruiting_companies WHERE company_id=?",Integer.class,company);
    }

    @Test void competingDecisionsOnlyCommitOnce() throws Exception {
        UUID proposal=proposal();
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        java.util.function.Function<Actor,Callable<Boolean>> attempt=reviewer->()->{
            start.await();
            try {
                controller.decide(reviewer,new Decision(company,1L,"VERIFIED",proposal,"Checked"));
                return true;
            } catch (ResponseStatusException ex) {
                assertThat(ex.getStatusCode().value()).isEqualTo(409);
                return false;
            }
        };
        try {
            var first=pool.submit(attempt.apply(admin));
            var second=pool.submit(attempt.apply(new Actor(successor,"ADMIN")));
            start.countDown();
            assertThat(first.get()).isNotEqualTo(second.get());
        } finally { pool.shutdownNow(); }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_entries WHERE resource_id=?",Integer.class,proposal)).isOne();
    }

    @Test void roleRevocationCreatesVacancyWithoutLockingAccount() {
        jdbc.update("""
            UPDATE user_roles SET revoked_at=now() WHERE user_id=? AND role_id=(SELECT id FROM roles WHERE code='RECRUITER')
            """,owner);
        assertThat(active()).isZero();
        assertThat(jdbc.queryForObject("SELECT state FROM users WHERE id=?",String.class,owner)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT state FROM handovers WHERE company_id=?",String.class,company)).isEqualTo("PENDING");
    }

    @Test void blockedOwnerAndPreviousApplicantCannotReacquireAccess() {
        UUID job=com.hiremind.SubmissionFixtures.posting(jdbc,company);
        UUID cv=com.hiremind.SubmissionFixtures.cv(jdbc,successor);
        jdbc.update("""
            INSERT INTO applications(candidate_id,job_id,resume_version_id,submitted_version_id)
            SELECT ?,id,?,current_version_id FROM jobs WHERE id=?
            """,successor,cv,job);
        jdbc.update("UPDATE users SET state='LOCKED' WHERE id=?",owner);
        jdbc.update("UPDATE users SET state='ACTIVE' WHERE id=?",owner);
        assertThat(active()).isZero();
        var transfer=jdbc.queryForObject("""
            UPDATE handovers SET successor_id=?,state='UNDER_REVIEW' WHERE company_id=? RETURNING id
            """,UUID.class,successor,company);
        UUID file=jdbc.queryForObject("""
            INSERT INTO files(owner_id,object_key,media_type,byte_size,checksum,purpose,state)
            VALUES (?,?,'application/pdf',123,'fixture','VERIFICATION','READY') RETURNING id
            """,UUID.class,successor,successor.toString());
        jdbc.update("INSERT INTO handover_proofs(handover_id,file_id,basis) VALUES (?,?,'fixture')",transfer,file);
        var approve=new Decision(company,2L,"APPROVE_HANDOVER",transfer,"Checked");
        assertThatThrownBy(()->controller.decide(new Actor(successor,"ADMIN"),approve))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        assertThatThrownBy(()->controller.decide(admin,approve))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThat(active()).isZero();
        assertThat(jdbc.queryForObject("SELECT state FROM handovers WHERE id=?",String.class,transfer)).isEqualTo("UNDER_REVIEW");
        controller.decide(admin,new Decision(company,2L,"REJECT_HANDOVER",transfer,"Conflict"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM handovers WHERE company_id=? AND state='PENDING'",
            Integer.class,company)).isOne();
    }
}
