package com.hiremind.modules.application.internal;

import com.hiremind.modules.auth.api.WorkIdentity;
import com.hiremind.modules.application.internal.SubmissionService.*;
import com.hiremind.SubmissionFixtures;
import com.hiremind.modules.offer.api.OfferBook;
import com.hiremind.modules.offer.api.OfferBook.*;
import java.time.Instant;
import com.hiremind.modules.interview.api.InterviewBook.Command;
import com.hiremind.modules.interview.api.InterviewBook.Criterion;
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
class SubmissionTest {
    @Container static final PostgreSQLContainer postgres=new PostgreSQLContainer(DockerImageName.parse(
        "pgvector/pgvector:pg17@sha256:cf134a767f474095eeba57e0117be8e568e011a63f33fbf252f14c9b760f8e6f")
        .asCompatibleSubstituteFor("postgres"));
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",postgres::getJdbcUrl);
        registry.add("spring.datasource.username",postgres::getUsername);
        registry.add("spring.datasource.password",postgres::getPassword);
    }
    @Autowired JdbcTemplate db;
    @Autowired SubmissionService service;
    @Autowired ApplicationController controller;
    @Autowired WorkflowController flow;
    @Autowired OfferController offers;
    @Autowired OfferBook offerBook;
    private Issue terms(long rev) {
        return new Issue(rev,jd,new Terms("Backend","Hà Nội","25 triệu gross","Toàn thời gian",
            java.time.LocalDate.now().plusDays(10)),null,starts);
    }
    private UUID publish(UUID id,long rev) {
        offers.send("owner",id,UUID.randomUUID(),terms(rev));
        return db.queryForObject("SELECT id FROM offers WHERE application_id=? AND state='SENT'",UUID.class,id);
    }
    private long offerRev(UUID offer){
        return db.queryForObject("SELECT rev FROM offers WHERE id=?",Long.class,offer);
    }
    private Decision decide(long rev,UUID offer,String action){
        return new Decision(rev,offerRev(offer),null,offer,action,"Test reason");
    }
    private UUID accepted(UUID id){
        var offer=publish(id,3);
        offers.respond("candidate",id,offer,UUID.randomUUID(),decide(4,offer,"ACCEPT"));
        return offer;
    }
    private UUID cancellation(UUID id,UUID offer){
        offers.cancel("candidate",id,offer,UUID.randomUUID(),decide(5,offer,null));
        return db.queryForObject("SELECT id FROM offer_cancellations WHERE application_id=?",UUID.class,id);
    }
    private void runExpiry(){
        tx.executeWithoutResult(s->new OfferExpiry(db,offerBook,events).expire());
    }
    private void assertPhase(UUID id,String state) {
        assertThat(controller.detail("candidate",id)).containsEntry("state",state);
    }
    @Test void directOfferIsPrivateUntilSentAndAFrozenVersionCannotBeReused(){
        var id=shortlisted();
        assertThatThrownBy(()->offers.draft("candidate",id,terms(3),null)).hasMessageContaining("403");
        var draft=offers.draft("owner",id,terms(3),null).get("offerId");
        assertThat(controller.detail("candidate",id).get("offers")).isEqualTo(List.of());
        assertThat(controller.detail("owner",id).get("offers").toString()).contains("DRAFT");
        var issued=offers.send("owner",id,key,terms(4));
        assertThat(offers.send("owner",id,key,terms(4)).getBody()).isEqualTo(issued.getBody());
        assertThatThrownBy(()->offers.send("owner",id,key,terms(5))).hasMessageContaining("409");
        assertPhase(id,"OFFERED");
        assertThat(controller.detail("candidate",id).get("interviews")).isEqualTo(List.of());
        assertThatThrownBy(()->publish(id,5)).hasMessageContaining("409");
        assertThatThrownBy(()->db.update("UPDATE offers SET compensation='changed' WHERE id=?",draft)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(()->db.update("UPDATE applications SET state='HIRED',closed_at=now() WHERE id=?",id)).isInstanceOf(DataAccessException.class);
        offers.revoke("owner",id,draft,UUID.randomUUID(),decide(5,draft,null));
        assertPhase(id,"OFFER_REVIEW");
        UUID replacement=publish(id,6);
        assertThat(replacement).isNotEqualTo(draft);
        assertThatThrownBy(()->offers.respond("candidate",id,draft,key,decide(7,draft,"ACCEPT"))).hasMessageContaining("409");
        offers.respond("candidate",id,replacement,key,decide(7,replacement,"DECLINE"));
        assertPhase(id,"OFFER_DECLINED");
        assertThatThrownBy(()->controller.detail("owner",id)).hasMessageContaining("404");
        assertThatThrownBy(()->service.submit("candidate",UUID.randomUUID(),data(false))).hasMessageContaining("409");
    }
    @Test void acceptingIsNotHiringAndOnlyCompanyMayConfirmOnce(){
        var id=shortlisted();
        var offer=accepted(id);
        assertPhase(id,"OFFER_ACCEPTED");
        var hire=decide(5,offer,null);
        assertThatThrownBy(()->offers.hire("candidate",id,key,hire)).hasMessageContaining("403");
        assertThatThrownBy(()->flow.withdraw("candidate",id,key,new WorkflowController.Withdraw(5L))).hasMessageContaining("409");
        var result=offers.hire("owner",id,key,hire);
        assertThat(offers.hire("owner",id,key,hire).getBody()).isEqualTo(result.getBody());
        assertPhase(id,"HIRED");
        assertThatThrownBy(()->controller.preview("owner",id)).hasMessageContaining("404");
        assertThatThrownBy(()->service.submit("candidate",UUID.randomUUID(),data(false))).hasMessageContaining("409");
        assertThat(db.queryForObject("SELECT count(*) FROM application_history WHERE application_id=? AND event_type='HireConfirmed'",Integer.class,id)).isOne();
    }
    @Test void cancellingAfterAcceptanceKeepsTheSignedOfferAndRevokesTheRecruiter(){
        var id=shortlisted();var offer=accepted(id);var request=cancellation(id,offer);
        assertThatThrownBy(()->offers.hire("owner",id,key,decide(6,offer,null))).hasMessageContaining("409");
        var confirm=new Decision(6L,null,1L,null,"CONFIRM",null);
        assertThatThrownBy(()->offers.reply("candidate",id,request,key,confirm)).hasMessageContaining("403");
        offers.reply("owner",id,request,key,confirm);
        assertPhase(id,"CANCELLED_AFTER_ACCEPTANCE");
        assertThat(db.queryForObject("SELECT state FROM offers WHERE id=?",String.class,offer)).isEqualTo("ACCEPTED");
        assertThatThrownBy(()->controller.detail("owner",id)).hasMessageContaining("404");
        assertThatThrownBy(()->service.submit("candidate",UUID.randomUUID(),data(false))).hasMessageContaining("409");
    }
    @Test void unopposedWithdrawalRestoresHiringButDisputeNeedsSupport() {
        var id=shortlisted();var offer=accepted(id);var request=cancellation(id,offer);
        var withdrawal=new Decision(6L,null,1L,null,"WITHDRAW",null);
        assertThatThrownBy(()->offers.reply("owner",id,request,key,withdrawal)).hasMessageContaining("403");
        offers.reply("candidate",id,request,key,withdrawal);
        offers.cancel("owner",id,offer,key,decide(7,offer,null));
        var another=db.queryForObject("SELECT id FROM offer_cancellations WHERE offer_id=? AND state='PENDING'",UUID.class,offer);
        offers.reply("candidate",id,another,UUID.randomUUID(),new Decision(8L,null,1L,null,"DISPUTE","Disagree"));
        assertThatThrownBy(()->offers.hire("owner",id,key,decide(9,offer,null))).hasMessageContaining("409");
        assertThat(db.queryForObject("SELECT cause FROM offer_cases WHERE request_id=?",String.class,another)).isEqualTo("DISPUTE");
    }

    @Test void unansweredRequestEscalatesOnceAndOnlyVerifiedResolutionCanCancel(){
        var id=shortlisted();var offer=accepted(id);var request=cancellation(id,offer);
        db.update("UPDATE offer_cancellations SET due_at=now() WHERE id=?",request);
        runExpiry();runExpiry();
        assertPhase(id,"OFFER_ACCEPTED");
        var user=UUID.randomUUID();
        db.update("INSERT INTO users(id,email,display_name,state,email_verified_at) VALUES (?,?,'Ops','ACTIVE',now())",user,user+"@example.test");
        when(identity.actor("ops")).thenReturn(new WorkIdentity.Actor(user,"ADMIN"));
        var finding=new Finding(2L,"CANCEL","Verified privately","Candidate statement","Company statement");
        assertThatThrownBy(()->offers.resolve("ops",request,finding)).hasMessageContaining("403");
        db.update("INSERT INTO admin_permissions(user_id,permission) VALUES (?,'OFFER_REVIEW')",user);
        assertThat(offers.cases("ops").stream().filter(row->row.get("id").equals(request))).hasSize(1);
        offers.resolve("ops",request,finding);
        assertPhase(id,"CANCELLED_AFTER_ACCEPTANCE");
        assertThat(controller.detail("candidate",id).toString()).doesNotContain("Verified privately","Company statement");
    }

    private UUID overdue(UUID id) {
        return tx.execute(s->{
            UUID offer=db.queryForObject("""
                INSERT INTO offers(application_id,job_id,jd_id,version_no,state,position,location,compensation,conditions,
                    start_date,expires_at,sender,sent_at)
                VALUES (?,?,?,1,'SENT','Backend','HN','salary','terms',current_date+7,now(),?,now()-interval '1 day') RETURNING id
                """,UUID.class,id,job,jd,owner);
            service.step(owner,id,"OfferSent","OFFERED","Offer",true);
            return offer;
        });
    }
    @Test void lateAcceptanceCommitsExpiryAndEnablesWithdrawalAndReapplication(){
        var id=shortlisted();var offer=overdue(id);
        assertThat(offers.respond("candidate",id,offer,key,decide(4,offer,"ACCEPT")).getStatusCode().value()).isEqualTo(409);
        assertPhase(id,"OFFER_REVIEW");
        flow.withdraw("candidate",id,key,new WorkflowController.Withdraw(5L));
        assertThat(service.submit("candidate",UUID.randomUUID(),data(false)).applicationId()).isNotEqualTo(id);
    }
    @Test void suspendedCompanyDoesNotStopClockOrBlockWithdrawal(){
        var id=shortlisted();var offer=overdue(id);
        db.update("UPDATE companies SET operation='SUSPENDED' WHERE id=?",company);
        runExpiry();runExpiry();
        assertPhase(id,"OFFER_REVIEW");
        assertThat(db.queryForObject("SELECT state FROM offers WHERE id=?",String.class,offer)).isEqualTo("EXPIRED");
        db.update("UPDATE companies SET operation='ACTIVE' WHERE id=?",company);
        assertThat(controller.detail("owner",id)).containsEntry("state","OFFER_REVIEW");
        assertThatThrownBy(()->offers.respond("candidate",id,offer,key,decide(5,offer,"ACCEPT"))).hasMessageContaining("409");
        db.update("UPDATE companies SET operation='SUSPENDED' WHERE id=?",company);
        flow.withdraw("candidate",id,key,new WorkflowController.Withdraw(5L));
        assertPhase(id,"WITHDRAWN");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"REJECTED","WITHDRAWN","HIRED","CANCELLED_AFTER_ACCEPTANCE","OFFER_DECLINED"})
    void terminalDecisionsRemoveRecruiterAccessToPrivateMaterials(String terminal){
        UUID id=service.submit("candidate",key,data(true)).applicationId();
        flow.change("owner",id,action(1,"NOTE",null));
        flow.change("owner",id,action(2,"REQUEST",null));
        var document=db.queryForObject("SELECT id FROM document_requests WHERE application_id=?",UUID.class,id);
        flow.link("candidate",id,document,new WorkflowController.Link(3L,"https://example.test/private"));
        flow.change("owner",id,action(4,"REVIEW",null));
        flow.change("owner",id,action(5,"SHORTLIST",null));
        assertThat(controller.detail("owner",id)).containsEntry("allowed",true);
        switch(terminal){
            case "WITHDRAWN" -> flow.withdraw("candidate",id,key,new WorkflowController.Withdraw(6L));
            case "REJECTED" -> flow.change("owner",id,action(6,"REJECT",null));
            default -> {
                var sent=publish(id,6);
                offers.respond("candidate",id,sent,key,decide(7,sent,terminal.equals("OFFER_DECLINED")?"DECLINE":"ACCEPT"));
                if(terminal.equals("HIRED"))offers.hire("owner",id,key,decide(8,sent,null));
                if(terminal.equals("CANCELLED_AFTER_ACCEPTANCE")){
                    offers.cancel("candidate",id,sent,key,decide(8,sent,null));
                    var request=db.queryForObject("SELECT id FROM offer_cancellations WHERE offer_id=?",UUID.class,sent);
                    offers.reply("owner",id,request,key,new Decision(9L,null,1L,null,"CONFIRM",null));
                }
            }
        }
        assertPhase(id,terminal);
        assertThatThrownBy(()->controller.detail("owner",id)).hasMessageContaining("404");
        assertThatThrownBy(()->controller.preview("owner",id)).hasMessageContaining("404");
        assertThatThrownBy(()->flow.read("owner",id,document)).hasMessageContaining("404");
        assertThat(db.queryForObject("SELECT count(*) FROM consent_grants WHERE application_id=? AND revoked_at IS NULL",
            Integer.class,id)).isZero();
        assertThat(controller.closed("owner",job,0).toString()).contains(terminal).doesNotContain("private","notes","resume","allowed","email","offers");
    }

    @Test void simultaneousAcceptRevokeAndCancelHireEachHaveOneWinner() throws Exception {
        var id=shortlisted();var offer=publish(id,3);
        var accept=decide(4,offer,"ACCEPT");
        raceOffers(()->offers.respond("candidate",id,offer,key,accept),()->offers.revoke("owner",id,offer,key,accept));
        assertThat(controller.detail("candidate",id).get("state")).isIn("OFFER_ACCEPTED","OFFER_REVIEW");
        if("OFFER_REVIEW".equals(controller.detail("candidate",id).get("state"))){
            var second=publish(id,5);
            offers.respond("candidate",id,second,UUID.randomUUID(),decide(6,second,"ACCEPT"));
        }
        var active=db.queryForObject("SELECT id FROM offers WHERE application_id=? AND state='ACCEPTED'",UUID.class,id);
        var cmd=decide((Long)controller.detail("candidate",id).get("rev"),active,null);
        raceOffers(()->offers.cancel("candidate",id,active,key,cmd),()->offers.hire("owner",id,key,cmd));
        boolean hired="HIRED".equals(controller.detail("candidate",id).get("state"));
        assertThat(db.queryForObject("SELECT count(*) FROM offer_cancellations WHERE application_id=?",Integer.class,id)).isEqualTo(hired?0:1);
    }
    private void raceOffers(Runnable a,Runnable b) throws Exception {
        var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try{
            var futures=List.of(a,b).stream().map(command->pool.submit(()->{
                start.await();
                try {command.run();return true;}
                catch(ResponseStatusException e){assertThat(e.getStatusCode().value()).isIn(404,409);return false;}
            })).toList();
            start.countDown();
            assertThat(futures.get(0).get(10,TimeUnit.SECONDS)).isNotEqualTo(futures.get(1).get(10,TimeUnit.SECONDS));
        }finally{pool.shutdownNow();}
    }
    @Autowired com.hiremind.modules.interview.api.InterviewBook book;
    @Autowired ApplicationEvents events;
    @Autowired org.springframework.transaction.support.TransactionTemplate tx;
    private final Instant starts=Instant.now().plusSeconds(3*86400).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

    private UUID shortlisted() {
        UUID id=submit().applicationId();
        flow.change("owner",id,action(1,"REVIEW",null));
        flow.change("owner",id,action(2,"SHORTLIST",null));
        return id;
    }
    private Command meeting(long rev,String action,UUID slot,UUID proposal) {
        return new Command(rev,action,slot,proposal,starts.plusSeconds(action.equals("INVITE")?0:7200),
            "Asia/Ho_Chi_Minh",45,"Backend","ONLINE","https://example.test/meet","private reason",null,
            "Chosen feedback",List.of(new Criterion("Coding","Why?","confidential")));
    }
    private UUID invite(UUID id,long rev) {
        flow.interview("owner",id,meeting(rev,"INVITE",null,null));
        return db.queryForObject("SELECT id FROM interview_slots WHERE application_id=? AND active",UUID.class,id);
    }
    private UUID changeTime(UUID id,UUID slot) {
        flow.interview("candidate",id,meeting(4,"CONFIRM",slot,null));
        assertThat(reminders(slot)).isEqualTo(2);
        flow.interview("candidate",id,meeting(5,"REQUEST_CHANGE",slot,null));
        assertThat(reminders(slot)).isZero();
        return db.queryForObject("SELECT id FROM reschedule_requests WHERE slot_id=?",UUID.class,slot);
    }
    private int reminders(UUID slot) {
        return db.queryForObject("SELECT count(*) FROM interview_reminders WHERE slot_id=?",Integer.class,slot);
    }
    private void passTime(UUID slot) {
        db.update("UPDATE interview_slots SET starts_at=now()-interval '2 hours',reply_by=null WHERE id=?",slot);
    }
    @Test void earlyReplyCutoffBlocksConfirmationAndRestoresState() {
        var id=shortlisted();var slot=invite(id,3);
        db.update("UPDATE interview_slots SET reply_by=now()-interval '1 minute' WHERE id=?",slot);
        assertThatThrownBy(()->flow.interview("candidate",id,meeting(4,"CONFIRM",slot,null))).hasMessageContaining("409");
        tx.executeWithoutResult(s->new InterviewExpiry(db,book,events).expire());
        assertThat(controller.detail("candidate",id)).containsEntry("state","SHORTLISTED");
        assertThat(reminders(slot)).isZero();
    }
    @Test void anUnconfirmedInviteCannotBeAcceptedAtStartEvenBeforeWorkerRuns() {
        var id=shortlisted();var slot=invite(id,3);
        db.update("UPDATE interview_slots SET starts_at=now(),reply_by=null WHERE id=?",slot);
        assertThatThrownBy(()->flow.interview("candidate",id,meeting(4,"CONFIRM",slot,null))).hasMessageContaining("409");
        for(int i=0;i<2;i++)tx.executeWithoutResult(s->new InterviewExpiry(db,book,events).expire());
        var detail=controller.detail("candidate",id);
        assertThat(detail).containsEntry("state","SHORTLISTED").containsEntry("rev",5L);
        assertThat(detail.get("interviews").toString()).contains("EXPIRED").doesNotContain("NO_SHOW");
        assertThat(db.queryForObject("SELECT count(*) FROM application_history WHERE application_id=? AND event_type='InterviewExpired'",
            Integer.class,id)).isOne();
    }
    @Test void reminderPreferencesAndCalendarConflictsArePersonal() {
        var id=shortlisted();var slot=invite(id,3);
        flow.interview("candidate",id,meeting(4,"CONFIRM",slot,null));
        db.update("UPDATE interview_reminders SET due_at=now() WHERE slot_id=? AND hours_before=24",slot);
        var from=starts.minusSeconds(1);var to=starts.plusSeconds(1);
        assertThat(controller.calendar("candidate",from,to).get(0)).containsEntry("reminder",24);
        controller.reminders("candidate",new com.hiremind.modules.interview.api.InterviewBook.Reminders(false,true));
        assertThat(controller.calendar("candidate",from,to).get(0)).containsEntry("reminder",null);
        assertThat(controller.calendar("owner",from,to).get(0)).containsEntry("reminder",24);
        job=SubmissionFixtures.posting(db,company);
        jd=db.queryForObject("SELECT current_version_id FROM jobs WHERE id=?",UUID.class,job);
        var next=service.submit("candidate",UUID.randomUUID(),data(false)).applicationId();
        flow.change("owner",next,action(1,"REVIEW",null));
        flow.change("owner",next,action(2,"SHORTLIST",null));
        invite(next,3);
        assertThat(controller.detail("owner",id).get("interviews").toString()).contains("overlap=true").doesNotContain(next.toString());
        flow.interview("owner",id,meeting(5,"CANCEL",slot,null));
        assertThat(reminders(slot)).isZero();
        assertThat(controller.detail("candidate",next).get("interviews").toString()).contains("overlap=false");
    }
    @Test void lateDeclineDoesNotRestoreOldTimeAndNoShowNeedsAnEndedConfirmedSlot() {
        var id=shortlisted();var slot=invite(id,3);
        var p=changeTime(id,slot);
        passTime(slot);
        db.update("UPDATE reschedule_requests SET due_at=now()-interval '2 hours' WHERE id=?",p);
        flow.interview("owner",id,meeting(6,"DECLINE_CHANGE",slot,p));
        assertThat(controller.detail("candidate",id)).containsEntry("state","SHORTLISTED");
        var next=invite(id,7);
        flow.interview("candidate",id,meeting(8,"CONFIRM",next,null));
        assertThatThrownBy(()->flow.interview("owner",id,meeting(9,"NO_SHOW",next,null))).hasMessageContaining("409");
        passTime(next);
        flow.interview("owner",id,meeting(9,"NO_SHOW",next,null));
        assertThat(controller.detail("candidate",id)).containsEntry("state","SHORTLISTED");
        assertThat(controller.detail("candidate",id).get("interviews").toString()).contains("NO_SHOW").doesNotContain("private reason");
    }
    @Test void changingTimeInvalidatesLinksAndClocksWithoutDisclosingOtherMeetings() {
        var id=shortlisted();
        assertThatThrownBy(()->flow.interview("candidate",id,meeting(3,"INVITE",null,null))).hasMessageContaining("403");
        UUID slot=invite(id,3);
        assertThatThrownBy(()->invite(id,4)).hasMessageContaining("409");
        UUID request=changeTime(id,slot);
        assertThatThrownBy(()->flow.interview("candidate",id,meeting(6,"ACCEPT_CHANGE",slot,request))).hasMessageContaining("403");
        flow.interview("owner",id,meeting(6,"ACCEPT_CHANGE",slot,request));
        assertThatThrownBy(()->flow.interview("candidate",id,meeting(7,"CONFIRM",slot,null))).hasMessageContaining("409");
        var calendar=controller.calendar("candidate",starts.minusSeconds(100),starts.plusSeconds(8000));
        assertThat(calendar).hasSize(1);
        var current=(UUID)calendar.get(0).get("id");
        assertThat(current).isNotEqualTo(slot);
        assertThat(calendar.get(0)).containsEntry("zone","Asia/Ho_Chi_Minh")
            .containsEntry("starts_at",java.sql.Timestamp.from(starts.plusSeconds(7200)));
        assertThat(reminders(slot)).isZero();
        assertThat(reminders(current)).isEqualTo(2);
        when(identity.actor("other")).thenReturn(new WorkIdentity.Actor(UUID.randomUUID(),"RECRUITER"));
        assertThat(controller.calendar("other",starts.minusSeconds(100),starts.plusSeconds(8000))).isEmpty();
        assertThatThrownBy(()->flow.interview("other",id,meeting(7,"CANCEL",current,null))).hasMessageContaining("404");
        flow.withdraw("candidate",id,UUID.randomUUID(),new WorkflowController.Withdraw(7L));
        assertThat(reminders(current)).isZero();
        assertThat(controller.detail("candidate",id).get("interviews").toString()).contains("CANCELLED").doesNotContain("example.test/meet");
    }

    @Test void decliningChangeRequiresBothPeopleAndLateResponsesCannotRevivePastTime() {
        var id=shortlisted();var slot=invite(id,3);
        var p=changeTime(id,slot);
        flow.interview("owner",id,meeting(6,"DECLINE_CHANGE",slot,p));
        flow.interview("candidate",id,meeting(7,"CONFIRM",slot,null));
        assertThat(reminders(slot)).isZero();
        assertThatThrownBy(()->flow.interview("candidate",id,meeting(8,"CONFIRM",slot,null))).hasMessageContaining("409");
        flow.interview("owner",id,meeting(8,"CONFIRM",slot,null));
        assertThat(reminders(slot)).isEqualTo(2);
        flow.interview("owner",id,meeting(9,"REQUEST_CHANGE",slot,null));
        assertThatThrownBy(()->flow.interview("candidate",id,meeting(10,"ACCEPT_CHANGE",slot,p))).hasMessageContaining("409");
        passTime(slot);
        db.update("UPDATE reschedule_requests SET due_at=now()-interval '2 hours',proposed_at=now()-interval '1 hour' WHERE slot_id=? AND status='PENDING'",slot);
        tx.executeWithoutResult(s->new InterviewExpiry(db,book,events).expire());
        assertThat(controller.detail("candidate",id)).containsEntry("state","SHORTLISTED");
        assertThat(controller.detail("candidate",id).get("interviews").toString()).contains("EXPIRED").doesNotContain("NO_SHOW");
        assertThat(reminders(slot)).isZero();
    }

    @Test void secondRoundDeclinePreservesCompletedRoundAndPublishesOnlyChosenFeedback() {
        var id=shortlisted();var slot=invite(id,3);
        flow.interview("candidate",id,meeting(4,"CONFIRM",slot,null));
        assertThatThrownBy(()->flow.interview("owner",id,meeting(5,"COMPLETE",slot,null))).hasMessageContaining("409");
        passTime(slot);
        flow.interview("owner",id,meeting(5,"COMPLETE",slot,null));
        assertThat(controller.detail("owner",id).get("interviews").toString()).contains("confidential","private reason");
        var next=invite(id,6);
        flow.interview("candidate",id,meeting(7,"DECLINE",next,null));
        var view=controller.detail("candidate",id);
        assertThat(view).containsEntry("state","INTERVIEWED");
        assertThat(view.get("interviews").toString()).contains("COMPLETED","DECLINED","Chosen feedback")
            .doesNotContain("confidential","private reason","private_note","criteria");
    }

    @Test void concurrentCancellationAndConfirmationHaveOneWinner() throws Exception {
        var id=shortlisted();var slot=invite(id,3);
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try{
            var futures=List.of("owner","candidate").stream().map(actor->pool.submit(()->{
                start.await();
                try{flow.interview(actor,id,meeting(4,actor.equals("owner")?"CANCEL":"CONFIRM",slot,null));return true;}
                catch(ResponseStatusException e){assertThat(e.getStatusCode().value()).isEqualTo(409);return false;}
            })).toList();
            start.countDown();
            assertThat(futures.get(0).get()).isNotEqualTo(futures.get(1).get());
            assertThat(controller.detail("candidate",id)).containsEntry("rev",5L);
        }finally{pool.shutdownNow();}
    }
    @MockitoBean WorkIdentity identity;
    final UUID candidate=UUID.randomUUID(),owner=UUID.randomUUID(),company=UUID.randomUUID(),key=UUID.randomUUID();
    UUID job,cv,jd;
    @BeforeEach void setup() {
        for (UUID u:List.of(owner,candidate)) db.update("""
            INSERT INTO users(id,email,display_name,state,email_verified_at) VALUES (?,?,'Demo','ACTIVE',now())
            """,u,u+"@example.test");
        db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code='RECRUITER'",owner);
        db.update("INSERT INTO companies(id,name,verification) VALUES (?,'Demo','VERIFIED')",company);
        db.update("INSERT INTO recruiter_profiles(id,user_id,work_email,verified_at) VALUES (?,?,?,now())",owner,owner,"work"+owner+"@example.test");
        db.update("INSERT INTO memberships(company_id,recruiter_id,state) VALUES (?,?,'ACTIVE')",company,owner);
        job=SubmissionFixtures.posting(db,company);
        jd=db.queryForObject("SELECT current_version_id FROM jobs WHERE id=?",UUID.class,job);
        cv=SubmissionFixtures.cv(db,candidate);
        when(identity.actor("candidate")).thenReturn(new WorkIdentity.Actor(candidate,"CANDIDATE"));
        when(identity.actor("owner")).thenReturn(new WorkIdentity.Actor(owner,"RECRUITER"));
        when(identity.normalize(anyString())).thenAnswer(call->call.getArgument(0));
    }
    Submit data(boolean analysis) {
        return new Submit(job,jd,cv,"apply@example.test","0900000000","Test",true,analysis,"recruiter-1");
    }
    Receipt submit() {return service.submit("candidate",key,data(false));}
    void rejected(String status) {
        assertThatThrownBy(this::submit).isInstanceOf(ResponseStatusException.class).hasMessageContaining(status);
    }

    @Test void concurrentRetriesReturnOneReceiptAndOneEvent() throws Exception {
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(4);
        try {
            var futures=new ArrayList<Future<Receipt>>();
            for(int i=0;i<4;i++) futures.add(pool.submit(()->{start.await();return submit();}));
            start.countDown();
            Receipt receipt=futures.get(0).get(15,TimeUnit.SECONDS);
            for(var f:futures) assertThat(f.get(15,TimeUnit.SECONDS)).isEqualTo(receipt);
            assertThatThrownBy(()->service.submit("candidate",key,data(true))).isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
            assertThatThrownBy(()->service.submit("candidate",UUID.randomUUID(),data(false))).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
            assertThat(db.queryForObject("SELECT count(*) FROM command_receipts WHERE application_id=?",Integer.class,receipt.applicationId())).isOne();
            assertThat(db.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id=?",Integer.class,receipt.applicationId())).isOne();
            assertThat(db.queryForObject("""
                SELECT count(*) FROM outbox_deliveries d JOIN outbox_events e ON e.id=d.event_id WHERE aggregate_id=?
                """,Integer.class,receipt.applicationId())).isEqualTo(2);
            when(identity.actor("candidate")).thenReturn(new WorkIdentity.Actor(candidate,"RECRUITER"));
            rejected("403");
        } finally {pool.shutdownNow();}
    }

    @Test void readyCvDoesNotRequireParsingAndContactAndVersionsAreFrozen() {
        SubmissionFixtures.version(db,job,false);
        UUID id=submit().applicationId();
        db.update("UPDATE candidates SET phone='0911111111' WHERE id=?",candidate);
        db.update("UPDATE resumes SET slot=NULL,archived_at=now() WHERE candidate_id=?",candidate);
        SubmissionFixtures.version(db,job,true);
        var detail=controller.detail("owner",id);
        assertThat(detail).containsEntry("phone","0900000000").containsEntry("resume_version_id",cv)
            .containsEntry("submitted_version_id",jd).containsEntry("allowed",false);
        assertThat(db.queryForObject("SELECT count(*) FROM ai_tasks WHERE resume_version_id=?",Integer.class,cv)).isZero();
        assertThat(db.queryForObject("SELECT action FROM consent_events WHERE scope_key=?",String.class,id.toString())).isEqualTo("DENY");
        assertThatThrownBy(()->db.update("UPDATE application_snapshots SET phone=NULL WHERE application_id=?",id)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(()->db.update("UPDATE applications SET submitted_version_id=? WHERE id=?",UUID.randomUUID(),id)).isInstanceOf(DataAccessException.class);
        assertThat(submit().applicationId()).isEqualTo(id);
    }

    @Test void changedPublishedVersionRequiresNewConfirmation() {
        UUID replacement=SubmissionFixtures.version(db,job,true);
        rejected("409");
        assertThatThrownBy(()->db.update("""
            INSERT INTO applications(candidate_id,job_id,resume_version_id,submitted_version_id) VALUES (?,?,?,?)
            """,candidate,job,cv,jd)).isInstanceOf(DataAccessException.class);
        jd=replacement;
        assertThat(submit().submittedVersionId()).isEqualTo(replacement);
    }

    @Test void expiredPausedRestrictedClosedAndSuspendedCannotReceiveApplications() {
        db.update("UPDATE jobs SET closes_at=now()-interval '1 minute' WHERE id=?",job);
        rejected("409");
        db.update("UPDATE jobs SET state='PAUSED',closes_at=now()+interval '1 hour' WHERE id=?",job);
        rejected("409");
        db.update("UPDATE jobs SET state='OPEN' WHERE id=?",job);
        db.update("INSERT INTO job_restrictions(job_id,actor_id,reason) VALUES (?,?,'Test')",job,owner);
        rejected("409");
        db.update("UPDATE job_restrictions SET lifted_at=now() WHERE job_id=?",job);
        db.update("UPDATE companies SET operation='SUSPENDED' WHERE id=?",company);
        rejected("409");
        db.update("UPDATE companies SET operation='ACTIVE' WHERE id=?",company);
        db.update("UPDATE jobs SET state='CLOSED' WHERE id=?",job);
        rejected("409");
    }

    @Test void ownPostingAndForeignOrArchivedFilesAreRejected() {
        UUID own=SubmissionFixtures.cv(db,owner);
        UUID valid=cv;
        cv=own;
        rejected("404");
        when(identity.actor("candidate")).thenReturn(new WorkIdentity.Actor(owner,"CANDIDATE"));
        rejected("403");
        when(identity.actor("candidate")).thenReturn(new WorkIdentity.Actor(candidate,"CANDIDATE"));
        cv=valid;
        db.update("UPDATE files SET state='QUARANTINED' WHERE owner_id=?",candidate);
        rejected("404");
        db.update("UPDATE files SET state='READY' WHERE owner_id=?",candidate);
        db.update("UPDATE resumes SET archived_at=now(),slot=NULL WHERE candidate_id=?",candidate);
        rejected("404");
    }

    @Test void accessTracksHandoverAndIndependentRestrictions() {
        UUID id=submit().applicationId();
        when(identity.actor("personal")).thenReturn(new WorkIdentity.Actor(owner,"CANDIDATE"));
        assertThatThrownBy(()->controller.detail("personal",id)).isInstanceOf(ResponseStatusException.class);
        assertThat(controller.list("personal",job,null,0,"","",null).get("items")).isEqualTo(List.of());
        db.update("UPDATE jobs SET state='CLOSED' WHERE id=?",job);
        assertThat(controller.detail("owner",id)).containsEntry("state","APPLIED");
        db.update("UPDATE companies SET operation='SUSPENDED' WHERE id=?",company);
        db.update("INSERT INTO job_restrictions(job_id,actor_id,reason) VALUES (?,?,'Test')",job,owner);
        db.update("UPDATE companies SET operation='ACTIVE' WHERE id=?",company);
        assertThatThrownBy(()->controller.detail("owner",id)).isInstanceOf(ResponseStatusException.class);
        db.update("UPDATE job_restrictions SET lifted_at=now() WHERE job_id=?",job);
        assertThat(controller.detail("owner",id)).containsEntry("state","APPLIED");
        db.update("UPDATE memberships SET state='REVOKED' WHERE company_id=?",company);
        assertThatThrownBy(()->controller.detail("owner",id)).isInstanceOf(ResponseStatusException.class);
        UUID next=UUID.randomUUID();
        db.update("INSERT INTO users(id,email,display_name,state,email_verified_at) VALUES (?,?,'Next','ACTIVE',now())",
            next,next+"@example.test");
        db.update("INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE code='RECRUITER'",next);
        db.update("INSERT INTO recruiter_profiles(id,user_id,work_email,verified_at) VALUES (?,?,?,now())",
            next,next,"work"+next+"@example.test");
        db.update("INSERT INTO memberships(company_id,recruiter_id,state) VALUES (?,?,'ACTIVE')",company,next);
        when(identity.actor("next")).thenReturn(new WorkIdentity.Actor(next,"RECRUITER"));
        assertThat(controller.detail("next",id)).containsEntry("resume_version_id",cv);
        assertThatThrownBy(()->controller.detail("owner",id)).isInstanceOf(ResponseStatusException.class);
        assertThat(db.queryForObject("SELECT state FROM jobs WHERE id=?",String.class,job)).isEqualTo("CLOSED");
        db.update("UPDATE applications SET state='REJECTED',closed_at=now(),waiting_on='NONE' WHERE id=?",id);
        assertThatThrownBy(()->controller.detail("next",id)).isInstanceOf(ResponseStatusException.class);
        assertThat(controller.detail("candidate",id)).containsEntry("state","REJECTED");
    }

    @Test void applicationGrantHasIndependentLifetime() {
        UUID id=service.submit("candidate",key,data(true)).applicationId();
        var revoke=new Consent(false,(UUID)controller.detail("candidate",id).get("grant_id"),"recruiter-1");
        assertThat(revoke.grantId()).isNotNull();
        assertThatThrownBy(()->service.changeConsent("owner",id,revoke)).isInstanceOf(ResponseStatusException.class);
        service.changeConsent("candidate",id,revoke);
        assertThat(controller.detail("owner",id)).containsEntry("allowed",false);
        service.changeConsent("candidate",id,new Consent(true,null,"recruiter-1"));
        assertThat(controller.detail("candidate",id).get("grant_id")).isNotNull().isNotEqualTo(revoke.grantId());
        assertThatThrownBy(()->service.changeConsent("candidate",id,revoke)).isInstanceOf(ResponseStatusException.class);
        assertThat(db.queryForObject("SELECT count(*) FROM consent_events WHERE scope_key=?",Integer.class,id.toString())).isEqualTo(3);
    }

    private WorkflowController.Change action(long rev,String name,UUID target) {
        return new WorkflowController.Change(rev,name,"private","OTHER","Public reply",true,target,
            "Check skills","Certificate",java.time.Instant.now().plusSeconds(3600));
    }

    @Test void withdrawDuringRestrictionThenReapplyAndReplay() {
        UUID id=submit().applicationId(),withdraw=UUID.randomUUID();
        db.update("INSERT INTO job_restrictions(job_id,actor_id,reason) VALUES (?,?,'Test')",job,owner);
        var w=new WorkflowController.Withdraw(1L);
        var result=flow.withdraw("candidate",id,withdraw,w);
        db.update("UPDATE job_restrictions SET lifted_at=now() WHERE job_id=?",job);
        assertThat(submit().applicationId()).isEqualTo(id);
        cv=SubmissionFixtures.cvVersion(db,candidate,3);
        var next=service.submit("candidate",UUID.randomUUID(),data(false)).applicationId();
        assertThat(flow.withdraw("candidate",id,withdraw,w)).isEqualTo(result);
        assertThat(controller.detail("candidate",next)).containsEntry("previous_id",id).containsEntry("cv_number",3);
        assertThat(controller.detail("candidate",id)).containsEntry("next_id",next);
        assertThatThrownBy(()->controller.preview("owner",id)).isInstanceOf(ResponseStatusException.class);
        assertThat(controller.detail("owner",next)).containsEntry("state","APPLIED");
    }

    @Test void replacementIsAtomicAndDoesNotCarryConsent() {
        UUID id=service.submit("candidate",key,data(true)).applicationId(),retry=UUID.randomUUID();
        cv=SubmissionFixtures.cvVersion(db,candidate,2);
        db.execute("CREATE FUNCTION fail_snapshot() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'fixture' USING ERRCODE='23514'; END $$");
        db.execute("CREATE TRIGGER fail_snapshot BEFORE INSERT ON application_snapshots FOR EACH ROW EXECUTE FUNCTION fail_snapshot()");
        try {
            assertThatThrownBy(()->service.submit("candidate",retry,data(false),id,1L)).isInstanceOf(ResponseStatusException.class);
        } finally {db.execute("DROP TRIGGER fail_snapshot ON application_snapshots");}
        assertThat(controller.detail("owner",id)).containsEntry("allowed",true).containsEntry("state","APPLIED").containsEntry("rev",1L);
        assertThat(db.queryForObject("SELECT count(*) FROM application_history WHERE application_id=?",Integer.class,id)).isOne();
        var next=service.submit("candidate",retry,data(false),id,1L);
        assertThat(service.submit("candidate",retry,data(false),id,1L)).isEqualTo(next);
        assertThat(controller.detail("candidate",id)).containsEntry("allowed",false).containsEntry("state","WITHDRAWN");
        assertThat(controller.detail("owner",next.applicationId())).containsEntry("allowed",false).containsEntry("resume_version_id",cv);
        assertThat(db.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id=?",Integer.class,id)).isOne();
    }

    @Test void reviewAndReplacementCannotBothWin() throws Exception {
        UUID id=submit().applicationId();
        cv=SubmissionFixtures.cvVersion(db,candidate,2);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var tasks=List.<Callable<Object>>of(()->service.submit("candidate",UUID.randomUUID(),data(false),id,1L),
                ()->{flow.change("owner",id,action(1,"REVIEW",null));return true;});
            int wins=0;
            for(var f:pool.invokeAll(tasks)) {
                try {f.get();wins++;} catch(ExecutionException ex) {assertThat(ex.getCause()).isInstanceOf(ResponseStatusException.class);}
            }
            assertThat(wins).isOne();
            assertThat(db.queryForObject("SELECT count(*) FROM applications WHERE job_id=? AND closed_at IS NULL",Integer.class,job)).isOne();
        } finally {pool.shutdownNow();}
    }

    @Test void transitionsNotesAndClosedProjectionRespectScope() {
        UUID id=submit().applicationId();
        when(identity.actor("foreign")).thenReturn(new WorkIdentity.Actor(UUID.randomUUID(),"RECRUITER"));
        for(String actor:List.of("foreign","candidate"))
            assertThatThrownBy(()->flow.change(actor,id,action(1,"REVIEW",null))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->flow.change("owner",id,action(1,"SHORTLIST",null))).isInstanceOf(ResponseStatusException.class);
        flow.change("owner",id,action(1,"NOTE",null));
        assertThat(controller.detail("owner",id).get("notes").toString()).contains("private");
        assertThatThrownBy(()->flow.change("owner",id,action(1,"REVIEW",null))).hasMessageContaining("409");
        flow.change("owner",id,action(2,"REVIEW",null));
        var day=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        assertThat(controller.list("owner",job,null,0,"REVIEWING",id.toString(),day).toString()).contains(id.toString());
        assertThat(controller.list("owner",job,null,0,"REVIEWING","",day.minusDays(1)).get("items")).isEqualTo(List.of());
        flow.change("owner",id,action(3,"SHORTLIST",null));
        flow.change("owner",id,action(4,"REJECT",null));
        assertThat(controller.detail("candidate",id).toString()).contains("Public reply").doesNotContain("private","OTHER","notes");
        assertThatThrownBy(()->controller.detail("owner",id)).isInstanceOf(ResponseStatusException.class);
        assertThat(controller.closed("owner",job,0).toString()).contains("REJECTED").doesNotContain("private","email","notes","resume");
        assertThat(controller.closed("foreign",job,0).get("items")).isEqualTo(List.of());
        assertThatThrownBy(()->service.submit("candidate",UUID.randomUUID(),data(false))).hasMessageContaining("409");
    }

    @Test void termsNeedExplicitConsentAndNeverReplaceOriginalJD() {
        UUID id=service.submit("candidate",key,data(true)).applicationId();
        SubmissionFixtures.version(db,job,true);
        assertThat(controller.detail("candidate",id)).doesNotContainKey("proposal");
        SubmissionFixtures.version(db,job,true,"Middle","Backend");
        UUID first=db.queryForObject("SELECT id FROM job_change_acknowledgements WHERE application_id=?",UUID.class,id);
        flow.change("candidate",id,action(2,"DECLINE_JD",first));
        UUID next=SubmissionFixtures.version(db,job,true,"Senior","Backend");
        assertThat(db.queryForObject("""
            SELECT count(*) FROM outbox_events e JOIN outbox_deliveries d ON e.id=d.event_id
            WHERE e.aggregate_id=? AND e.event_type='TermsProposed' AND d.consumer='Notification'
            """,Integer.class,id)).isEqualTo(2);
        var row=controller.detail("candidate",id);
        assertThat(row).containsEntry("effective_version_id",jd).containsEntry("allowed",true);
        UUID target=(UUID)((Map<?,?>)row.get("proposal")).get("target");
        assertThatThrownBy(()->flow.change("candidate",id,action(4,"ACCEPT_JD",first))).hasMessageContaining("409");
        flow.change("candidate",id,action(4,"ACCEPT_JD",target));
        assertThat(controller.detail("owner",id)).containsEntry("submitted_version_id",jd)
            .containsEntry("effective_version_id",next).containsEntry("allowed",false);
        assertThatThrownBy(()->service.changeConsent("candidate",id,new Consent(true,null,"recruiter-1",jd))).hasMessageContaining("409");
        service.changeConsent("candidate",id,new Consent(true,null,"recruiter-1",next));
        assertThat(db.queryForObject("SELECT job_version_id FROM consent_grants WHERE application_id=? AND revoked_at IS NULL",UUID.class,id)).isEqualTo(next);
        assertThatThrownBy(()->SubmissionFixtures.version(db,job,true,"Senior","Sales")).isInstanceOf(DataAccessException.class);
    }

    @Test void supplementalLinkStaysPrivateToTheRequestAndBlankReplyUsesStandardResult() {
        UUID id=submit().applicationId();
        flow.change("owner",id,action(1,"REQUEST",null));
        UUID target=db.queryForObject("SELECT id FROM document_requests WHERE application_id=?",UUID.class,id);
        for (String url:List.of("javascript:void(0)","https://user@example.test","bad url"))
            assertThatThrownBy(()->flow.link("candidate",id,target,new WorkflowController.Link(2L,url))).hasMessageContaining("422");
        var link=new WorkflowController.Link(2L,"https://example.test/portfolio");
        assertThatThrownBy(()->flow.link("candidate",id,UUID.randomUUID(),link)).hasMessageContaining("409");
        flow.link("candidate",id,target,link);
        assertThat(controller.detail("owner",id).get("documents").toString()).contains(link.url());
        assertThatThrownBy(()->flow.link("candidate",id,target,link)).hasMessageContaining("409");
        flow.change("owner",id,action(3,"REVIEW",null));
        flow.change("owner",id,new WorkflowController.Change(4L,"REJECT",null,"OTHER"," ",true,null,null,null,null));
        assertThat(controller.detail("candidate",id).get("history").toString()).contains("Hồ sơ chưa được chọn");
        assertThat(controller.closed("owner",job,0).toString()).doesNotContain(link.url());
    }

    @Test void documentDeadlineIsNotARejection() {
        UUID id=submit().applicationId();
        for(int i=1;i<=5;i+=2) {
            flow.change("owner",id,action(i,"REQUEST",null));
            UUID target=db.queryForObject("SELECT id FROM document_requests WHERE application_id=? AND state='PENDING'",UUID.class,id);
            if(i==1) flow.change("candidate",id,action(2,"DECLINE_DOCUMENT",target));
            if(i==3) flow.change("owner",id,action(4,"CANCEL_DOCUMENT",target));
        }
        db.update("UPDATE document_requests SET created_at=now()-interval '1 hour',due_at=now()-interval '1 minute' WHERE application_id=? AND state='PENDING'",id);
        new DocumentExpiry(db).expire();
        assertThat(controller.detail("owner",id).get("documents").toString()).contains("DECLINED","CANCELLED","EXPIRED");
        assertThat(db.queryForMap("SELECT state,waiting_on,rev FROM applications WHERE id=?",id))
            .containsEntry("state","APPLIED").containsEntry("rev",7L).containsEntry("waiting_on","RECRUITER");
    }

    @Test void rollbackLeavesNeitherReceiptNorPartialApplication() {
        db.execute("CREATE FUNCTION fail_delivery() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'fixture' USING ERRCODE='23514'; END $$");
        db.execute("CREATE TRIGGER fail_delivery BEFORE INSERT ON outbox_deliveries FOR EACH ROW EXECUTE FUNCTION fail_delivery()");
        try {rejected("409");} finally {db.execute("DROP TRIGGER fail_delivery ON outbox_deliveries");}
        assertThat(db.queryForObject("SELECT count(*) FROM applications WHERE job_id=?",Integer.class,job)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM command_receipts WHERE actor_id=?",Integer.class,candidate)).isZero();
        assertThat(submit().applicationId()).isNotNull();
    }
}
