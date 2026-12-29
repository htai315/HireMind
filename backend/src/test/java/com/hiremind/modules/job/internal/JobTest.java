package com.hiremind.modules.job.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.ai.api.SearchModels;
import com.hiremind.modules.job.internal.DiscoveryController.Choice;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;
import com.hiremind.modules.job.internal.JobDesk.Command;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@Testcontainers
class JobTest {
    @Container static final PostgreSQLContainer postgres=new PostgreSQLContainer(DockerImageName.parse(
        "pgvector/pgvector:pg17@sha256:cf134a767f474095eeba57e0117be8e568e011a63f33fbf252f14c9b760f8e6f")
        .asCompatibleSubstituteFor("postgres"));
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",postgres::getJdbcUrl);
        registry.add("spring.datasource.username",postgres::getUsername);
        registry.add("spring.datasource.password",postgres::getPassword);
    }

    @Autowired JdbcTemplate db;
    @Autowired JobDesk desk;
    @Autowired JobController api;
    @Autowired DiscoveryController discovery;
    @Autowired TransactionTemplate tx;
    @MockitoBean SearchModels models;
    @MockitoBean WorkIdentity identity;
    UUID owner=UUID.randomUUID(),admin=UUID.randomUUID(),company=UUID.randomUUID(),id;
    String tag="key"+company.toString().substring(0,8);
    Instant end=Instant.now().plusSeconds(86400);

    @BeforeEach void setup() {
        for (var user:List.of(owner,admin)) {
            String role=user.equals(owner)?"RECRUITER":"ADMIN";
            db.update("INSERT INTO users(id,email,display_name,state,email_verified_at) VALUES (?,?,'Demo','ACTIVE',now())",
                user,user+"@example.test");
            db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code=?",user,role);
            when(identity.actor(role)).thenReturn(new WorkIdentity.Actor(user,role));
        }
        db.update("INSERT INTO companies(id,name,verification) VALUES (?,?,'VERIFIED')",company,tag);
        db.update("INSERT INTO recruiter_profiles(id,user_id,work_email,verified_at) VALUES (?,?,?,now())",owner,owner,"work"+owner+"@example.test");
        db.update("INSERT INTO memberships(company_id,recruiter_id,state) VALUES (?,?,'ACTIVE')",company,owner);
        for (String p:List.of("JOB_REVIEW","JOB_EXTEND","JOB_RESTRICT"))
            db.update("INSERT INTO admin_permissions(user_id,permission) VALUES (?,?)",admin,p);
    }

    JobDraft draft(String title) {
        return terms(title,"RANGE","MONTH",8000000L,15000000L,"HYBRID");
    }
    JobDraft terms(String title,String pay,String period,Long low,Long high,String mode) {
        return new JobDraft(title,"Backend","Junior","FULL_TIME","1 năm",2,end,mode,"Hà Nội, Huế","Việt Nam",
            "WEEKLY","Asia/Ho_Chi_Minh",false,true,pay,"GROSS",period,low,high,
            "Dịch vụ ứng dụng","Java | Kotlin\nSpring Boot\n2: SQL | Docker | Git","TypeScript","Bảo hiểm","Trao đổi");
    }
    Command command(String action,JobDraft body) {
        return new Command(id,id==null?null:db.queryForObject("SELECT rev FROM jobs WHERE id=?",Long.class,id),action,
            id==null?null:db.queryForList("SELECT id FROM job_reviews WHERE job_id=? AND state='PENDING'",UUID.class,id)
            .stream().findFirst().orElse(null),null,body,"Lý do thử",end.plusSeconds(86400));
    }
    void post(String session,String action) {desk.execute(session,command(action,null));}
    void submit(String title) {id=desk.execute("RECRUITER",command("submit",draft(title)));}
    void publish() {submit("Backend");post("ADMIN","approve");}
    List<?> search(String... filters) {
        var params=new HashMap<String,String>();
        params.put("company",tag);
        for(int i=0;i<filters.length;i+=2) params.put(filters[i],filters[i+1]);
        return (List<?>)api.search("",params).get("items");
    }

    private float[] vector(int n){
        float[] values=new float[384];values[n]=1;return values;
    }
    private void index(int dimension){
        UUID version=(UUID)api.get(id).get("version_id");
        db.update("UPDATE job_embedding_runs SET lease_until=now()+interval '1 minute' WHERE version_id=?",version);
        var worker=new JobIndexWorker(db,tx,models);
        var lease=new JobIndexWorker.Lease(version,1);
        tx.executeWithoutResult(s->worker.publish(lease,List.of(new JobIndexWorker.Part("title","Backend"),
            new JobIndexWorker.Part("mandatory","Java")),List.of(vector(dimension),vector(dimension))));
    }
    private UUID candidate(String session){
        UUID u=UUID.randomUUID();
        db.update("INSERT INTO users(id,email,display_name,state,email_verified_at) VALUES (?,?,'Demo','ACTIVE',now())",u,u+"@example.test");
        db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code='CANDIDATE'",u);
        db.update("INSERT INTO candidates(id,user_id) VALUES (?,?)",u,u);
        db.update("INSERT INTO career_goals(candidate_id,target_position,mode) VALUES (?,'AI Engineer','TARGET')",u);
        when(identity.actor(session)).thenReturn(new WorkIdentity.Actor(u,"CANDIDATE"));
        return u;
    }
    private Map<String,String> hybrid(){
        return Map.of("company",tag,"mode","hybrid","q","dịch vụ máy chủ");
    }

    @Test void collapsePassagesThenRejectOldIndexAndApplyEveryFilter() {
        publish();index(0);
        when(models.embed(anyList())).thenReturn(List.of(vector(0)));
        var result=api.search("",hybrid());
        assertThat(result).containsEntry("outcome","RRF");
        var rows=(List<?>)result.get("items");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).toString()).contains("vector_rank=1","secondary=Java","evidence=Backend");
        for(var filter:List.of(Map.of("minimum","10000000"),Map.of("noOffice","true"),
                Map.of("location","Paris"),Map.of("skill","JavaScript"),Map.of("work_mode","REMOTE"))){
            var query=new HashMap<>(hybrid());query.putAll(filter);
            assertThat(api.search("",query).get("items")).isEqualTo(List.of());
        }
        var old=api.get(id).get("version_id");
        submit("Replacement");post("ADMIN","approve");
        assertThat(db.queryForObject("SELECT count(*) FROM job_embeddings WHERE version_id=?",Integer.class,old)).isZero();
        assertThat(api.search("",hybrid()).get("items")).isEqualTo(List.of());
        assertThat(search("mode","hybrid","q","Replacement")).hasSize(1);
        index(0);
        db.update("UPDATE job_embeddings SET model_key='old' WHERE version_id=?",api.get(id).get("version_id"));
        assertThat(api.search("",hybrid()).get("items")).isEqualTo(List.of());
    }

    @Test void rerankingOnlyReordersTheFilteredHeadAndFallsBackWithoutChangingMembership(){
        publish();index(0);
        UUID best=id;
        id=null;submit("Engineering");post("ADMIN","approve");index(1);
        when(models.embed(anyList())).thenReturn(List.of(vector(0)));
        var revision=db.queryForObject("SELECT rev FROM ranking_settings",Long.class);
        Choice enable=new Choice("RERANK",null,null,null,null,revision,true);
        assertThatThrownBy(()->discovery.change("ADMIN",enable)).hasMessageContaining("403");
        db.update("INSERT INTO admin_permissions(user_id,permission) VALUES (?,'SEARCH_RANKING')",admin);
        discovery.change("ADMIN",enable);
        try {
            assertThatThrownBy(()->discovery.change("ADMIN",enable)).hasMessageContaining("409");
            when(models.scores(anyString(),anyList())).thenReturn(List.of(0.0,1.0))
                .thenThrow(new ResourceAccessException("offline"));
            var reranked=api.search("",hybrid());
            var merged=api.search("",hybrid());
            var off=new HashMap<>(hybrid());off.put("rerank","off");
            var baseline=api.search("",off);
            assertThat(reranked).containsEntry("outcome","RERANKED");
            assertThat(merged).containsEntry("outcome","RRF_FALLBACK");
            assertThat(merged.get("items")).isEqualTo(baseline.get("items"));
            assertThat(((Map<?,?>)((List<?>)reranked.get("items")).get(0)).get("id")).isEqualTo(id);
            assertThat(((Map<?,?>)((List<?>)baseline.get("items")).get(0)).get("id")).isEqualTo(best);
            verify(models,times(2)).scores(anyString(),anyList());
            assertThat(db.queryForObject("SELECT count(*) FROM search_metrics WHERE config_rev=?",Integer.class,revision+1)).isGreaterThanOrEqualTo(3);
        } finally {
            discovery.change("ADMIN",new Choice("RERANK",null,null,null,null,revision+1,false));
        }
    }

    @Test void recommendationConsentHardSalaryHideAndUndoStayPersonal(){
        publish();index(0);
        var c=candidate("first");candidate("other");
        var query=Map.of("mode","personal","company",tag);
        assertThatThrownBy(()->api.search("first",query)).hasMessageContaining("409");
        verifyNoInteractions(models);
        var grant=new Choice("GRANT",null,null,null,null,null,null);
        discovery.change("first",grant);discovery.change("other",grant);
        when(models.embed(List.of("AI Engineer"))).thenReturn(List.of(vector(0)));
        db.update("""
            INSERT INTO preferences(candidate_id,kind,importance,criteria)
            VALUES (?,'SALARY','REQUIRED',jsonb_build_object('value','10 triệu VND gross/tháng'))
            """,c);
        assertThat(api.search("first",query).get("items")).isEqualTo(List.of());
        db.update("UPDATE preferences SET criteria=jsonb_build_object('value','8 triệu gross/tháng') WHERE candidate_id=?",c);
        assertThat(((List<?>)api.search("first",query).get("items"))).hasSize(1);
        discovery.change("first",new Choice("SAVE",id,null,false,null,null,null));
        discovery.change("first",new Choice("HIDE_JOB",id,"LOCATION",false,null,null,null));
        discovery.change("first",new Choice("HIDE_COMPANY",company,"OTHER",false,null,null,null));
        assertThat(api.search("first",query).get("items")).isEqualTo(List.of());
        assertThat((List<?>)api.search("other",query).get("items")).hasSize(1);
        discovery.change("first",new Choice("HIDE_JOB",id,null,true,null,null,null));
        assertThat(api.search("first",query).get("items")).isEqualTo(List.of());
        discovery.change("first",new Choice("HIDE_COMPANY",company,null,true,null,null,null));
        assertThat((List<?>)api.search("first",Map.of("saved","true")).get("items")).hasSize(1);
        var g=(UUID)discovery.settings("first").get("grant");
        when(models.embed(anyList())).thenAnswer(call->{
            discovery.change("first",new Choice("REVOKE",null,null,null,g,null,null));
            return List.of(vector(0));
        });
        assertThatThrownBy(()->api.search("first",query)).hasMessageContaining("409");
        assertThat(discovery.settings("first").get("grant")).isNull();
    }

    @Test void careerSwitchNeverInventsExperienceAndHonoursSalaryAndOfficeRequirements(){
        id=desk.execute("RECRUITER",command("submit",terms("AI Engineer","RANGE","MONTH",8000000L,15000000L,"REMOTE")));
        post("ADMIN","approve");index(0);
        var c=candidate("switch");
        db.update("INSERT INTO experiences(candidate_id,employer,title,kind) VALUES (?,'Example','Java Developer','FULL_TIME')",c);
        discovery.change("switch",new Choice("GRANT",null,null,null,null,null,null));
        var query=Map.of("mode","personal","company",tag);
        when(models.embed(anyList())).thenReturn(List.of(vector(0)));
        assertThat((List<?>)api.search("switch",query).get("items")).hasSize(1);
        verify(models).embed(List.of("AI Engineer"));
        db.update("UPDATE career_goals SET mode='CURRENT' WHERE candidate_id=?",c);
        assertThat(discovery.profile(c).terms()).isEqualTo("Java Developer");
        db.update("UPDATE career_goals SET mode='MIXED' WHERE candidate_id=?",c);
        assertThat(discovery.profile(c).terms()).isEqualTo("AI Engineer Java Developer");
        db.update("UPDATE career_goals SET mode='TARGET' WHERE candidate_id=?",c);
        db.update("""
            INSERT INTO preferences(candidate_id,kind,importance,criteria)
            VALUES (?,'SALARY','REQUIRED',jsonb_build_object('value','12 triệu gross/tháng'))
            """,c);
        assertThat((List<?>)api.search("switch",query).get("items")).isEmpty();
        db.update("""
            UPDATE preferences SET kind='FREQUENCY',criteria=jsonb_build_object('value','Không đến văn phòng')
            WHERE candidate_id=?
            """,c);
        var result=api.search("switch",query);
        assertThat((List<?>)result.get("items")).isEmpty();
        assertThat(result).containsEntry("noOffice",true);
        assertThat(db.queryForList("SELECT title FROM experiences WHERE candidate_id=?",String.class,c))
            .containsExactly("Java Developer");
        discovery.change("switch",new Choice("SAVE",id,null,null,null,null,null));
        discovery.change("switch",new Choice("HIDE_COMPANY",company,"COMPANY",null,null,null,null));
        assertThat((List<?>)api.search("switch",Map.of("saved","true")).get("items")).isEmpty();
        discovery.change("switch",new Choice("HIDE_COMPANY",company,null,true,null,null,null));
        assertThat((List<?>)api.search("switch",Map.of("saved","true")).get("items")).hasSize(1);
    }

    @Test void modelOutageKeepsKeywordResultsAndJobAvailability(){
        publish();index(0);
        when(models.embed(anyList())).thenThrow(new ResourceAccessException("offline"));
        assertThat(search("mode","hybrid","q","backend")).hasSize(1);
        assertThat(api.get(id)).containsEntry("title","Backend");
        post("RECRUITER","close");
        assertThat(search("mode","hybrid","q","backend")).isEmpty();
    }

    @Test void onlyCurrentVersionIsSearchableAndNoVectorIsRequired() {
        id=desk.execute("RECRUITER",command("save",draft("Private")));
        assertThat(desk.desk("RECRUITER",id,"ALL",0)).containsKey("draft");
        assertThatThrownBy(()->desk.desk("ADMIN",id,"ALL",0)).isInstanceOf(ResponseStatusException.class);
        submit("Nền tảng");
        assertThat(search()).isEmpty();
        assertThatThrownBy(()->api.get(id)).isInstanceOf(ResponseStatusException.class);
        post("ADMIN","approve");
        assertThat(search("q","nen tang","skill","Java","location","ha noi")).hasSize(1);
        assertThat(search("skill","JavaScript")).isEmpty();
        assertThat(search("skill","C++")).isEmpty();
        var first=api.get(id);
        assertThat(db.queryForObject("SELECT count(*) FROM requirements WHERE job_version_id=? AND kind='AT_LEAST_N' AND min_count=2",
            Integer.class,first.get("version_id"))).isOne();
        submit("Cloudnative");
        assertThat(api.get(id)).isEqualTo(first);
        assertThat(search("q","cloudnative")).isEmpty();
        post("ADMIN","approve");
        assertThat(search("q","cloudnative")).hasSize(1);
        assertThat(search("q","nen tang")).isEmpty();
        assertThat(api.get(id)).containsEntry("version_no",2).containsEntry("closes_at",first.get("closes_at"));
        assertThatThrownBy(()->db.update("UPDATE job_versions SET title='bad' WHERE job_id=?",id)).isInstanceOf(DataAccessException.class);
    }

    @Test void strictMinimumChecksFloorBasisPeriodAndPresence() {
        publish();
        assertThat(search("minimum","10000000")).isEmpty();
        assertThat(search("minimum","8000000")).hasSize(1);
        assertThat(search("minimum","8000000","basis","NET")).isEmpty();
        assertThat(search("minimum","8000000","period","HOUR")).isEmpty();
        assertThat(search("noOffice","true")).isEmpty();
        assertThat(search("position","Backend","work_mode","HYBRID","level","Junior","employment","FULL_TIME")).hasSize(1);
    }

    @Test void closingInvalidatesPendingReviewAndCopyUsesAnotherId() {
        publish();
        submit("Pending");
        Command old=command("approve",null);
        post("RECRUITER","close");
        assertThatThrownBy(()->desk.execute("ADMIN",old)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->post("ADMIN","approve")).isInstanceOf(ResponseStatusException.class);
        assertThat(search()).isEmpty();
        assertThatThrownBy(()->post("RECRUITER","resume")).isInstanceOf(ResponseStatusException.class);
        post("ADMIN","restrict");
        post("ADMIN","lift");
        assertThat(search()).isEmpty();
        UUID copy=desk.execute("RECRUITER",new Command(null,null,"save",null,id,draft("Copy"),null,null));
        assertThat(copy).isNotEqualTo(id);
        assertThat(db.queryForObject("SELECT copied_from_id FROM jobs WHERE id=?",UUID.class,copy)).isEqualTo(id);
    }

    @Test void restrictionsDeadlinesAndIndependentExtensionPermission() {
        publish();
        post("RECRUITER","pause");
        assertThat(search()).isEmpty();
        post("RECRUITER","extend");
        post("ADMIN","approve");
        assertThat(search()).isEmpty();
        post("RECRUITER","resume");
        assertThat(search()).hasSize(1);
        post("ADMIN","restrict");
        assertThat(search()).isEmpty();
        db.update("UPDATE jobs SET closes_at=now()-interval '1 minute' WHERE id=?",id);
        post("ADMIN","lift");
        assertThat(search()).isEmpty();
        assertThatThrownBy(()->api.get(id)).isInstanceOf(ResponseStatusException.class).hasMessageContaining("410");
        post("RECRUITER","extend");
        db.update("UPDATE admin_permissions SET revoked_at=now() WHERE user_id=? AND permission='JOB_EXTEND'",admin);
        assertThatThrownBy(()->post("ADMIN","approve")).isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        db.update("UPDATE admin_permissions SET revoked_at=NULL WHERE user_id=?",admin);
        post("ADMIN","approve");
        assertThat(search()).hasSize(1);
        db.update("UPDATE companies SET operation='SUSPENDED' WHERE id=?",company);
        assertThat(search()).isEmpty();
        assertThatThrownBy(()->desk.desk("RECRUITER",id,"ALL",0)).isInstanceOf(ResponseStatusException.class);
    }

    @Test void returnRejectWithdrawAndSelfReviewGuard() {
        submit("Backend");
        when(identity.actor("self")).thenReturn(new WorkIdentity.Actor(owner,"ADMIN"));
        db.update("INSERT INTO admin_permissions(user_id,permission) VALUES (?,'JOB_REVIEW')",owner);
        assertThatThrownBy(()->post("self","approve")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->post("RECRUITER","approve")).isInstanceOf(ResponseStatusException.class);
        post("ADMIN","return");
        assertThat(desk.desk("RECRUITER",id,"ALL",0).get("events").toString()).contains("Lý do thử");
        submit("Edited");post("ADMIN","reject");
        submit("Updated");post("RECRUITER","withdraw");
        assertThat(search()).isEmpty();
        assertThatThrownBy(()->post("ADMIN","approve")).isInstanceOf(ResponseStatusException.class);
    }

    @Test void onlyComparableSalaryAndAttendancePassStrictFilters() {
        for (JobDraft d:List.of(terms("Upper","MAXIMUM","MONTH",null,25000000L,"REMOTE"),
                terms("Hour","FIXED","HOUR",100000L,null,"REMOTE"),
                terms("Project","FIXED","PROJECT",30000000L,null,"REMOTE"),
                terms("Below","MAXIMUM","MONTH",null,12000000L,"REMOTE"))) {
            id=null;
            id=desk.execute("RECRUITER",command("submit",d));
            post("ADMIN","approve");
        }
        assertThat(search("minimum","15000000")).isEmpty();
        var uncertain=search("minimum","15000000","uncertain","true");
        assertThat(uncertain).hasSize(1);
        assertThat(((Map<?,?>)uncertain.get(0)).get("title")).isEqualTo("Upper");
        assertThat(search("work_mode","REMOTE","allowed","viet nam")).hasSize(4);
        assertThat(search("work_mode","REMOTE","noOffice","true")).isEmpty();
    }

    @Test void badSalaryRollsBackAndDraftCanBeDiscarded() {
        assertThatThrownBy(()->desk.execute("RECRUITER",command("submit",
            terms("Invalid","RANGE","MONTH",15000000L,10000000L,"ONSITE"))))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("422");
        assertThat(db.queryForObject("SELECT count(*) FROM jobs WHERE company_id=?",Integer.class,company)).isZero();
        id=desk.execute("RECRUITER",command("save",draft("Draft")));
        assertThat(desk.desk("RECRUITER",null,"DRAFT",0).get("items").toString()).contains(id.toString());
        post("RECRUITER","discard");
        assertThatThrownBy(()->desk.desk("RECRUITER",id,"ALL",0)).isInstanceOf(ResponseStatusException.class);
    }

    @Test void handoverReassignsWithoutBypassingRestrictionOrGrantingOtherCompanyAccess() {
        publish();
        UUID next=UUID.randomUUID();
        db.update("INSERT INTO users(id,email,display_name,state,email_verified_at) VALUES (?,?,'Next','ACTIVE',now())",
            next,next+"@example.test");
        db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code='RECRUITER'",next);
        db.update("INSERT INTO recruiter_profiles(id,user_id,work_email,verified_at) VALUES (?,?,?,now())",
            next,next,"work"+next+"@example.test");
        when(identity.actor("next")).thenReturn(new WorkIdentity.Actor(next,"RECRUITER"));
        assertThatThrownBy(()->post("next","pause")).isInstanceOf(ResponseStatusException.class);
        post("ADMIN","restrict");
        db.update("UPDATE memberships SET state='REVOKED',ended_at=now() WHERE company_id=?",company);
        db.update("INSERT INTO memberships(company_id,recruiter_id,state) VALUES (?,?,'ACTIVE')",company,next);
        assertThatThrownBy(()->desk.desk("RECRUITER",id,"ALL",0)).isInstanceOf(ResponseStatusException.class);
        assertThat(desk.desk("next",id,"ALL",0)).containsKey("versions");
        assertThat(search()).isEmpty();
        post("ADMIN","lift");
        assertThat(search()).hasSize(1);
        post("next","pause");
        assertThat(search()).isEmpty();
    }

    @Test void concurrentWithdrawalAndApprovalHaveOneWinner() throws Exception {
        submit("Race");
        var approve=command("approve",null);
        var withdraw=command("withdraw",null);
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->run(start,"ADMIN",approve));
            var b=pool.submit(()->run(start,"RECRUITER",withdraw));
            start.countDown();
            assertThat(a.get()).isNotEqualTo(b.get());
            assertThat(search()).hasSize(a.get()?1:0);
        } finally {pool.shutdownNow();}
    }
    boolean run(CountDownLatch start,String session,Command command) throws Exception {
        start.await();
        try {desk.execute(session,command);return true;}
        catch (ResponseStatusException e) {assertThat(e.getStatusCode().value()).isEqualTo(409);return false;}
    }
}
