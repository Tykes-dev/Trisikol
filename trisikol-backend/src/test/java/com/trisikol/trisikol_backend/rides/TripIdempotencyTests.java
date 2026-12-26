package com.trisikol.trisikol_backend.rides;

import com.trisikol.test.TestApi;
import com.trisikol.trisikol_backend.auth.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.datasource.url=jdbc:h2:mem:idempotency-trips;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "trisikol.dispatch.require-location=false"})
@Import(TripWorkflowTests.RoutingStub.class)
class TripIdempotencyTests {
    @org.springframework.test.context.DynamicPropertySource
    static void disposableMysql(org.springframework.test.context.DynamicPropertyRegistry properties) {
        com.trisikol.test.DisposableMysql.register(properties);
    }
    @Value("${local.server.port}") int port;
    @Autowired AccountService accounts;
    @Autowired TripService trips;
    @Autowired JdbcTemplate jdbc;
    static final AtomicInteger next=new AtomicInteger(1000);
    @BeforeEach void isolateActiveState() {
        jdbc.update("UPDATE rides SET status='CANCELLED' WHERE status IN ('REQUESTED','OFFERED','ACCEPTED','IN_PROGRESS')");
        jdbc.update("DELETE FROM queue_entries");
    }
    TestApi.Session user(Account.Role role) throws Exception {
        var session=TestApi.create(accounts,port,role,String.format("0917666%04d",next.getAndIncrement()));
        if(role==Account.Role.DRIVER) trips.updateDriver(session.account().getId(),new TripService.VehicleInput(true,"FIXTURE","FIXTURE","Fixture tricycle"));
        return session;
    }
    JsonNode quote(TestApi.Session user,boolean walk) throws Exception {
        return user.api().request("POST",walk?"/driver/walk-in-quotes":"/passenger/quotes",TestApi.quoteInput(1),201);
    }
    List<java.net.http.HttpResponse<String>> parallel(TestApi api,String path,Object body,int n) throws Exception {
        api.get("/auth/csrf"); // Establish the post-login CSRF token before racing mutations.
        String json=TestApi.JSON.writeValueAsString(body); var start=new CountDownLatch(1); var pool=Executors.newFixedThreadPool(n);
        try {
            var jobs=new ArrayList<Future<java.net.http.HttpResponse<String>>>();
            for(int i=0;i<n;i++) jobs.add(pool.submit(()->{start.await();return api.send("POST",path,json,true);}));
            start.countDown(); var results=new ArrayList<java.net.http.HttpResponse<String>>();
            for(var job:jobs) results.add(job.get(30,TimeUnit.SECONDS)); return results;
        } finally {pool.shutdownNow();}
    }
    long scalar(String sql,Object... args) {return jdbc.queryForObject(sql,Long.class,args);}
    void repeatedAction(TestApi.Session driver,long id,String action) throws Exception {
        long events=scalar("SELECT COUNT(*) FROM ride_events WHERE ride_id=?",id);
        long notifications=scalar("SELECT COUNT(*) FROM notifications WHERE ride_id=?",id);
        var replies=parallel(driver.api(),"/driver/rides/"+id+"/"+action,Map.of(),4);
        for(var reply:replies) assertEquals(200,reply.statusCode());
        assertEquals(events+1,scalar("SELECT COUNT(*) FROM ride_events WHERE ride_id=?",id));
        // Every admin also receives the event. MySQL suites share synthetic
        // account history, unlike this class's otherwise empty H2 database.
        long recipients=2+scalar("SELECT COUNT(*) FROM app_users WHERE role='ADMIN'");
        assertEquals(notifications+recipients,scalar("SELECT COUNT(*) FROM notifications WHERE ride_id=?",id));
    }
    @Test void concurrentBookingAndLifecycleRetriesProduceOneTripCashAndEventPerStep() throws Exception {
        var passenger=user(Account.Role.PASSENGER);var driver=user(Account.Role.DRIVER);
        for(var reply:parallel(driver.api(),"/driver/queue/join",Map.of(),3)) assertEquals(200,reply.statusCode());
        assertEquals(1,scalar("SELECT COUNT(*) FROM queue_entries WHERE driver_id=?",driver.account().getId()));
        var quote=quote(passenger,false);var replies=parallel(passenger.api(),"/passenger/rides",Map.of("quoteId",quote.get("quoteId").asText()),4);
        var ids=new HashSet<Long>(); for(var reply:replies){assertEquals(201,reply.statusCode());ids.add(TestApi.JSON.readTree(reply.body()).get("id").asLong());}
        assertEquals(1,ids.size());long id=ids.iterator().next();
        assertEquals(1,scalar("SELECT COUNT(*) FROM rides WHERE quote_id=?",quote.get("quoteId").asText()));
        repeatedAction(driver,id,"accept");repeatedAction(driver,id,"start");repeatedAction(driver,id,"complete");
        assertEquals(1,scalar("SELECT COUNT(*) FROM cash_ledger WHERE ride_id=?",id));
        assertEquals(1,scalar("SELECT COUNT(*) FROM ride_events WHERE ride_id=? AND status='COMPLETED'",id));
        assertEquals("COMPLETED",passenger.api().get("/passenger/rides").get(0).get("status").asText());
        jdbc.update("UPDATE fare_quotes SET expires_at=? WHERE id=?",java.sql.Timestamp.from(Instant.now().minusSeconds(5)),quote.get("quoteId").asText());
        assertEquals(id,passenger.api().request("POST","/passenger/rides",Map.of("quoteId",quote.get("quoteId").asText()),201).get("id").asLong());
    }
    @Test void concurrentWalkInBookingAndCompletionConsumeOneQueueEntryAndKeepFeesZero() throws Exception {
        var driver=user(Account.Role.DRIVER);driver.api().request("POST","/driver/queue/join",Map.of(),200);
        var quote=quote(driver,true);var replies=parallel(driver.api(),"/driver/walk-ins",Map.of("quoteId",quote.get("quoteId").asText()),3);
        var ids=new HashSet<Long>();for(var reply:replies){assertEquals(201,reply.statusCode());ids.add(TestApi.JSON.readTree(reply.body()).get("id").asLong());}
        assertEquals(1,ids.size());long id=ids.iterator().next();
        assertEquals(0,scalar("SELECT COUNT(*) FROM queue_entries WHERE driver_id=?",driver.account().getId()));
        driver.api().request("POST","/driver/rides/"+id+"/start",Map.of(),200);
        for(var reply:parallel(driver.api(),"/driver/rides/"+id+"/complete",Map.of(),3))assertEquals(200,reply.statusCode());
        assertEquals(1,scalar("SELECT COUNT(*) FROM cash_ledger WHERE ride_id=?",id));
        assertEquals(0,jdbc.queryForObject("SELECT platform_due FROM cash_ledger WHERE ride_id=?",java.math.BigDecimal.class,id).signum());
    }
    @Test void competingCancelAndStartCannotResurrectCancelledTripOrCreateCash() throws Exception {
        var passenger=user(Account.Role.PASSENGER);var driver=user(Account.Role.DRIVER);
        driver.api().request("POST","/driver/queue/join",Map.of(),200);var quote=quote(passenger,false);
        long id=passenger.api().request("POST","/passenger/rides",Map.of("quoteId",quote.get("quoteId").asText()),201).get("id").asLong();
        driver.api().request("POST","/driver/rides/"+id+"/accept",Map.of(),200);
        var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->{start.await();return passenger.api().send("POST","/passenger/rides/"+id+"/cancel","{}",true).statusCode();});
            var b=pool.submit(()->{start.await();return driver.api().send("POST","/driver/rides/"+id+"/start","{}",true).statusCode();});start.countDown();
            var statuses=new ArrayList<>(List.of(a.get(30,TimeUnit.SECONDS),b.get(30,TimeUnit.SECONDS)));Collections.sort(statuses);assertEquals(List.of(200,409),statuses);
        } finally {pool.shutdownNow();}
        String state=jdbc.queryForObject("SELECT status FROM rides WHERE id=?",String.class,id);
        assertTrue(Set.of("CANCELLED","IN_PROGRESS").contains(state));assertEquals(0,scalar("SELECT COUNT(*) FROM cash_ledger WHERE ride_id=?",id));
        if(state.equals("CANCELLED"))driver.api().request("POST","/driver/rides/"+id+"/complete",Map.of(),409);
    }
    @Test void staleActorCannotLeaveQueueOrMutateAnActiveTripAfterCredentialRotation() throws Exception {
        var passenger=user(Account.Role.PASSENGER);var driver=user(Account.Role.DRIVER);
        driver.api().request("POST","/driver/queue/join",Map.of(),200);var quote=quote(passenger,false);
        long id=passenger.api().request("POST","/passenger/rides",Map.of("quoteId",quote.get("quoteId").asText()),201).get("id").asLong();
        driver.api().request("POST","/driver/rides/"+id+"/accept",Map.of(),200);
        accounts.changePassword(driver.account().getMobile(),TestApi.PASSWORD,"Fixture-new-private-password!");
        var transition=assertThrows(org.springframework.web.server.ResponseStatusException.class,()->trips.transition(driver.account(),id,"start"));
        assertEquals(403,transition.getStatusCode().value());
        var leave=assertThrows(org.springframework.web.server.ResponseStatusException.class,()->trips.leave(driver.account()));
        assertEquals(403,leave.getStatusCode().value());
        assertEquals("ACCEPTED",jdbc.queryForObject("SELECT status FROM rides WHERE id=?",String.class,id));
        assertEquals(0,scalar("SELECT COUNT(*) FROM cash_ledger WHERE ride_id=?",id));
    }
}
