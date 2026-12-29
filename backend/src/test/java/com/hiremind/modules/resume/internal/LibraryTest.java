package com.hiremind.modules.resume.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.candidate.api.CandidateAccess;
import com.hiremind.modules.storage.api.ResumeFiles;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
@SpringBootTest
class LibraryTest {
    @Container static final PostgreSQLContainer db=new PostgreSQLContainer(DockerImageName.parse(
        "pgvector/pgvector:pg17@sha256:cf134a767f474095eeba57e0117be8e568e011a63f33fbf252f14c9b760f8e6f")
        .asCompatibleSubstituteFor("postgres"));

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",db::getJdbcUrl);
        registry.add("spring.datasource.username",db::getUsername);
        registry.add("spring.datasource.password",db::getPassword);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired ResumeFiles files;
    LibraryController controller;
    ParsingWorker worker;
    final UUID user=UUID.randomUUID();
    final UUID candidate=UUID.randomUUID();
    final UUID resume=UUID.randomUUID();
    final UUID version=UUID.randomUUID();

    @BeforeEach void setup() {
        jdbc.update("""
            INSERT INTO users(id,email,display_name,state,email_verified_at)
            VALUES (?,?,'Test','ACTIVE',now())
            """,user,user+"@example.test");
        jdbc.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code='CANDIDATE'",user);
        jdbc.update("INSERT INTO candidates(id,user_id) VALUES (?,?)",candidate,user);
        jdbc.update("INSERT INTO resumes(id,candidate_id,name,slot) VALUES (?,?,'Demo',1)",resume,candidate);
        jdbc.update("""
            INSERT INTO files(id,owner_id,object_key,media_type,byte_size,checksum,purpose,state)
            VALUES (?,?,?,'application/pdf',100,'checksum','RESUME','READY')
            """,version,user,version.toString());
        jdbc.update("""
            INSERT INTO resume_versions(id,resume_id,candidate_id,version_no,file_id,original_name)
            VALUES (?,?,?,1,?,'demo.pdf')
            """,version,resume,candidate,version);
        var identity=mock(WorkIdentity.class);
        when(identity.actor("test")).thenReturn(new WorkIdentity.Actor(user,"CANDIDATE"));
        controller=new LibraryController(jdbc,new CandidateAccess(jdbc,identity),files,tx);
        worker=new ParsingWorker(jdbc,tx,files,"http://localhost");
    }

    private void change(long rev,String action) {
        tx.executeWithoutResult(status->controller.change("test",
            new LibraryController.Change(resume,rev,action,null,version)));
    }

    @Test void tenSlotsLimitResumesButAllowAnotherVersionAndReuseAfterArchive() {
        var storage=mock(ResumeFiles.class);
        var input=new MockMultipartFile("file",new byte[]{1});
        when(storage.validate(input)).thenReturn(new ResumeFiles.Upload("test.pdf","application/pdf",new byte[]{1}));
        when(storage.attach(eq(user),any())).thenAnswer(call->jdbc.queryForObject("""
            INSERT INTO files(owner_id,object_key,media_type,byte_size,checksum,purpose,state)
            VALUES (?,?,'application/pdf',1,'fixture','RESUME','READY') RETURNING id
            """,UUID.class,user,UUID.randomUUID().toString()));
        var identity=mock(WorkIdentity.class);
        when(identity.actor("test")).thenReturn(new WorkIdentity.Actor(user,"CANDIDATE"));
        var library=new LibraryController(jdbc,new CandidateAccess(jdbc,identity),storage,tx);
        change(1,"default");
        for (int i=1;i<10;i++) library.upload("test",input,"Test "+i,null,null,false);
        assertThatThrownBy(()->library.upload("test",input,"Extra",null,null,false))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("10 CV");
        assertThat(library.list("test")).hasSize(10);
        library.upload("test",input,null,resume,2L,false);
        assertThat(library.list("test")).hasSize(11);
        assertThat(jdbc.queryForObject("SELECT resume_version_id FROM resume_defaults WHERE candidate_id=?",UUID.class,candidate))
            .isEqualTo(version);
        change(3,"archive");
        library.upload("test",input,"New",null,null,false);
        assertThat(library.list("test")).hasSize(10);
    }

    @Test void filesAndVersionsCannotBeRepointed() {
        assertThatThrownBy(()->jdbc.update("UPDATE resume_versions SET version_no=3 WHERE id=?",version))
            .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(()->jdbc.update("UPDATE files SET object_key='changed' WHERE id=?",version))
            .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(()->jdbc.update("""
            WITH invalid AS (
                INSERT INTO files(owner_id,object_key,media_type,byte_size,checksum,purpose,state)
                VALUES (?,?,'application/pdf',1,'invalid','VERIFICATION','READY') RETURNING id)
            INSERT INTO resume_versions(resume_id,candidate_id,version_no,file_id,original_name)
            SELECT ?,?,2,id,'bad.pdf' FROM invalid
            """,user,UUID.randomUUID().toString(),resume,candidate)).isInstanceOf(DataAccessException.class);
        change(1,"default");
        change(2,"archive");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM resume_defaults WHERE candidate_id=?",Integer.class,candidate)).isZero();
        assertThatThrownBy(()->jdbc.update("INSERT INTO resume_defaults(candidate_id,resume_version_id) VALUES (?,?)",
            candidate,version)).isInstanceOf(DataAccessException.class);
    }

    @Test void lockedPdfBadZipAndLargeFileNeverReplaceSelection() throws Exception {
        change(1,"default");
        try (var pdf=new PDDocument(); var out=new ByteArrayOutputStream()) {
            pdf.addPage(new PDPage());
            pdf.protect(new StandardProtectionPolicy("test-owner","test-reader",new AccessPermission()));
            pdf.save(out);
            var file=new MockMultipartFile("file","locked.pdf","application/pdf",out.toByteArray());
            assertThatThrownBy(()->controller.upload("test",file,null,resume,2L,false))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("mật khẩu");
        }
        var bad=new MockMultipartFile("file","demo.docx","application/octet-stream",new byte[]{80,75,3,4});
        var large=new MockMultipartFile("file","big.pdf","application/pdf",new byte[10485761]);
        for (var file:List.of(bad,large)) assertThatThrownBy(()->controller.upload("test",file,null,resume,2L,false))
            .isInstanceOf(ResponseStatusException.class);
        assertThat(jdbc.queryForObject("SELECT resume_version_id FROM resume_defaults WHERE candidate_id=?",UUID.class,candidate))
            .isEqualTo(version);
    }

    @Test void revokeAndRegrantRejectsLateResult() {
        change(1,"parse");
        var first=tx.execute(status->worker.claim());
        assertThat(first).isNotNull();
        change(2,"revoke");
        change(3,"parse");
        var result=new ParsingWorker.Result(List.of(new ParsingWorker.Chunk("p1",1,"JavaScript, Docker")),List.of());
        tx.executeWithoutResult(status->worker.complete(first,result));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM source_chunks WHERE task_id=?",Integer.class,first.id())).isZero();
        var second=tx.execute(status->worker.claim());
        assertThat(second.id()).isNotEqualTo(first.id());
        tx.executeWithoutResult(status->worker.complete(second,result));
        var readout=tx.execute(s->controller.analysis("test",version));
        assertThat(((java.util.Map<?,?>)readout.get("skills")).keySet().stream().map(Object::toString))
            .containsExactlyInAnyOrder("JavaScript","Docker");
        change(4,"revoke");
        assertThatThrownBy(()->controller.analysis("test",version)).isInstanceOf(ResponseStatusException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM source_chunks WHERE resume_version_id=?",Integer.class,version)).isZero();
    }

    @Test void concurrentDefaultAndArchiveCheckTheSameRevision() throws Exception {
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        java.util.function.Function<String,Callable<Boolean>> action=kind->()->{
            start.await();
            try { change(1,kind); return true; }
            catch (ResponseStatusException ex) {
                assertThat(ex.getStatusCode().value()).isEqualTo(409);
                return false;
            }
        };
        try {
            var a=pool.submit(action.apply("archive"));
            var b=pool.submit(action.apply("default"));
            start.countDown();
            assertThat(a.get()).isNotEqualTo(b.get());
        } finally { pool.shutdownNow(); }
    }
}
