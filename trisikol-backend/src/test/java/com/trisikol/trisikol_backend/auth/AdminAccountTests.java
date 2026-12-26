package com.trisikol.trisikol_backend.auth;

import com.trisikol.test.TestApi;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = {
    com.trisikol.trisikol_backend.TrisikolBackendApplication.class, AdminAccountTests.Fixture.class}, properties = {
    "spring.datasource.url=jdbc:h2:mem:admin-account-tests;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
// Independent security scenarios need independent rate-limit windows. Production
// limits stay enabled; no bypass header or runtime switch is added.
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AdminAccountTests {
    @org.springframework.test.context.DynamicPropertySource
    static void disposableMysql(org.springframework.test.context.DynamicPropertyRegistry properties) {
        com.trisikol.test.DisposableMysql.register(properties);
    }
    static class Capture implements AccountEmailDelivery {
        final Map<String,String> links = new ConcurrentHashMap<>();
        public boolean available() { return true; }
        public void send(String recipient, String purpose, String link) { links.put(recipient, link); }
        String token(String recipient) throws Exception {
            for (int i=0; i<200 && !links.containsKey(recipient); i++) Thread.sleep(10);
            String link=links.get(recipient); assertNotNull(link); return link.substring(link.indexOf("&token=")+7);
        }
    }
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods=false) static class Fixture {
        @Bean @Primary Capture capture() { return new Capture(); }
    }
    @Value("${local.server.port}") int port;
    @Autowired AccountService accounts;
    @Autowired AccountRepository repository;
    @Autowired AccountEmailService emails;
    @Autowired JdbcTemplate jdbc;
    @Autowired Capture capture;
    @Autowired PlatformTransactionManager transactions;
    @Autowired com.trisikol.trisikol_backend.rides.TripService trips;
    private static final String REASON = "Owner confirmed in person for isolated recovery test";
    TestApi.Session user(String suffix, Account.Role role) throws Exception { return TestApi.create(accounts, port, role, "0917888"+suffix); }
    Map<String,Object> reset() { return Map.of("currentPassword",TestApi.PASSWORD,"reason",REASON); }
    String resetPath(TestApi.Session target) { return "/admin/accounts/"+target.account().getId()+"/reset-password"; }
    Long count(String table, String column, long id) { return jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE "+column+" = ?",Long.class,id); }

    @Test void resetPreservesHistoryRevokesSessionsAndRequiresUserChosenPassword() throws Exception {
        var admin=user("0001",Account.Role.ADMIN); var target=user("0002",Account.Role.PASSENGER); var other=user("0003",Account.Role.PASSENGER);
        long id=target.account().getId(); var driver=user("0004",Account.Role.DRIVER);
        jdbc.update("INSERT INTO fare_quotes (id,owner_id,source,category,policy_id,pickup_lat,pickup_lng,dropoff_lat,dropoff_lng,pickup_label,dropoff_label,distance_km,raw_fare,discount_amount,matrix_fare,service_fee,total_fare,route_json,created_at,expires_at) SELECT 'admin-recovery-history', ?, 'APP','REGULAR',id,15,120,15.01,120.01,'Fixture','Fixture',1,40,0,40,1,41,'[]',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP FROM fare_policies ORDER BY id LIMIT 1",id);
        jdbc.update("INSERT INTO rides (quote_id,passenger_id,status,created_at,updated_at) VALUES ('admin-recovery-history',?,'COMPLETED',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",id);
        jdbc.update("INSERT INTO cash_ledger (ride_id,driver_id,cash_collected,driver_net,platform_due,recorded_at) SELECT id, ?, 41,40,1,CURRENT_TIMESTAMP FROM rides WHERE quote_id='admin-recovery-history'",driver.account().getId());
        jdbc.update("INSERT INTO password_resets (token_hash,account_id,expires_at) VALUES (?, ?, CURRENT_TIMESTAMP)","e".repeat(64),id);
        var response=admin.api().send("POST",resetPath(target),TestApi.JSON.writeValueAsString(reset()),true);
        assertEquals(200,response.statusCode()); assertTrue(response.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        var data=TestApi.JSON.readTree(response.body()); String temporary=data.get("temporaryPassword").asText();
        assertTrue(temporary.length()>=24); assertTrue(Instant.parse(data.get("expiresAt").asText()).isAfter(Instant.now()));
        target.api().request("GET","/auth/me",null,401); assertNotNull(other.api().get("/auth/me"));
        assertEquals(401,new TestApi(port).login(target.account().getMobile(),TestApi.PASSWORD));
        var recovered=new TestApi(port); assertEquals(204,recovered.login(target.account().getMobile(),temporary));
        assertTrue(recovered.get("/auth/me").get("passwordChangeRequired").asBoolean());
        assertFalse(recovered.get("/auth/me").has("passwordHash"));
        assertEquals("PASSWORD_CHANGE_REQUIRED",recovered.request("GET","/passenger/rides",null,403).get("code").asText());
        recovered.request("PUT","/auth/profile",Map.of("name","Blocked name"),403);
        recovered.request("POST","/passenger/quotes",Map.of(),403);
        recovered.request("POST","/auth/password",Map.of("currentPassword",temporary,"newPassword","User-private-new-password!"),204);
        assertEquals(401,new TestApi(port).login(target.account().getMobile(),temporary));
        var finalLogin=new TestApi(port); assertEquals(204,finalLogin.login(target.account().getMobile(),"User-private-new-password!"));
        assertFalse(finalLogin.get("/auth/me").get("passwordChangeRequired").asBoolean());
        assertEquals(1,count("fare_quotes","owner_id",id)); assertEquals(1,count("rides","passenger_id",id));
        assertEquals(1,count("cash_ledger","driver_id",driver.account().getId()));
        assertEquals(0,count("password_resets","account_id",id)); assertEquals(1,count("account_security_events","target_id",id));
        var history=admin.api().get("/admin/accounts/"+id+"/security-events");
        assertEquals(REASON,history.get(0).get("reason").asText()); assertFalse(history.toString().contains(temporary));
        assertFalse(new AdminAccountService.TemporaryPassword(id,temporary,Instant.now()).toString().contains(temporary));
    }

    @Test void onlyAdminWithFreshPasswordReasonAndCsrfCanRecoverNonAdmin() throws Exception {
        var admin=user("0011",Account.Role.ADMIN); var target=user("0012",Account.Role.DRIVER); var passenger=user("0013",Account.Role.PASSENGER);
        assertEquals(403,admin.api().send("POST",resetPath(target),TestApi.JSON.writeValueAsString(reset()),false).statusCode());
        passenger.api().request("POST",resetPath(target),reset(),403);
        target.api().request("POST",resetPath(passenger),reset(),403);
        new TestApi(port).request("GET","/admin/accounts",null,401);
        admin.api().request("POST",resetPath(target),Map.of("currentPassword","wrong","reason",REASON),400);
        admin.api().request("POST",resetPath(target),Map.of("currentPassword",TestApi.PASSWORD,"reason","short"),400);
        admin.api().request("POST",resetPath(admin),reset(),403);
        admin.api().request("POST","/admin/accounts/999999/reset-password",reset(),404);
        assertEquals(0,count("account_security_events","target_id",target.account().getId()));
        assertNotNull(target.api().get("/auth/me"));
    }

    @Test void driverRecoveryRemovesOnlyItsQueueEntryAndTemporaryPasswordExpires() throws Exception {
        var admin=user("0021",Account.Role.ADMIN); var driver=user("0022",Account.Role.DRIVER); long id=driver.account().getId();
        jdbc.update("INSERT INTO queue_entries (driver_id,joined_at) VALUES (?,CURRENT_TIMESTAMP)",id);
        var data=admin.api().request("POST",resetPath(driver),reset(),200); String temp=data.get("temporaryPassword").asText();
        assertEquals(0,count("queue_entries","driver_id",id));
        assertEquals(2,count("account_security_events","target_id",id));
        var limited=new TestApi(port); assertEquals(204,limited.login(driver.account().getMobile(),temp));
        limited.request("GET","/driver/state",null,403);
        jdbc.update("UPDATE app_users SET temporary_password_expires_at = ? WHERE id = ?",java.sql.Timestamp.from(Instant.now().minusSeconds(5)),id);
        limited.request("GET","/auth/me",null,401);
        assertEquals(401,new TestApi(port).login(driver.account().getMobile(),temp));
    }

    @Test void emailReplacementRemainsPendingUntilUserVerifiesAndIsAudited() throws Exception {
        var admin=user("0031",Account.Role.ADMIN); var target=user("0032",Account.Role.PASSENGER); long id=target.account().getId();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var account=repository.lockById(id).orElseThrow(); account.requestEmail("old-0032@example.test"); account.verifyEmail(Instant.now()); repository.saveAndFlush(account);
        });
        String path="/admin/accounts/"+id+"/email";
        var data=admin.api().request("PUT",path,Map.of("currentPassword",TestApi.PASSWORD,"reason",REASON,"email","new-0032@example.test","emailVerifiedAt","forged"),200);
        assertEquals("old-0032@example.test",data.get("email").asText()); assertEquals("new-0032@example.test",data.get("pendingEmail").asText());
        assertEquals("old-0032@example.test",target.api().get("/auth/me").get("email").asText());
        emails.verify(capture.token("new-0032@example.test"));
        assertEquals("new-0032@example.test",target.api().get("/auth/me").get("email").asText());
        assertEquals(1,count("account_security_events","target_id",id));
        assertEquals("ADMIN_EMAIL_REQUESTED",admin.api().get("/admin/accounts/"+id+"/security-events").get(0).get("eventType").asText());
    }

    @Test void pagedSearchOnlyReturnsManagedRolesWithoutCredentialSecrets() throws Exception {
        var admin=user("0041",Account.Role.ADMIN); var driver=user("0042",Account.Role.DRIVER); var passenger=user("0043",Account.Role.PASSENGER);
        var page=admin.api().get("/admin/accounts?search="+driver.account().getMobile()+"&role=DRIVER");
        assertEquals(1,page.get("accounts").size()); assertEquals(driver.account().getId(),page.get("accounts").get(0).get("id").asLong());
        assertFalse(page.toString().contains("passwordHash")); assertFalse(page.toString().contains("credentialVersion"));
        assertTrue(admin.api().get("/admin/accounts?search="+admin.account().getMobile()).get("accounts").isEmpty());
        admin.api().request("GET","/admin/accounts?role=ADMIN",null,400);
        admin.api().request("GET","/admin/accounts?page=-1",null,400);
        passenger.api().request("GET","/admin/accounts/"+driver.account().getId()+"/security-events",null,403);
    }

    @Test void activeTripBlocksResetAndEmailWithoutPartialChanges() throws Exception {
        var admin=user("0051",Account.Role.ADMIN); var target=user("0052",Account.Role.PASSENGER); long id=target.account().getId();
        jdbc.update("INSERT INTO fare_quotes (id,owner_id,source,category,policy_id,pickup_lat,pickup_lng,dropoff_lat,dropoff_lng,pickup_label,dropoff_label,distance_km,raw_fare,discount_amount,matrix_fare,service_fee,total_fare,route_json,created_at,expires_at) SELECT 'admin-recovery-active', ?, 'APP','REGULAR',id,15,120,15.01,120.01,'Fixture','Fixture',1,40,0,40,1,41,'[]',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP FROM fare_policies ORDER BY id LIMIT 1",id);
        jdbc.update("INSERT INTO rides (quote_id,passenger_id,status,created_at,updated_at) VALUES ('admin-recovery-active',?,'IN_PROGRESS',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",id);
        admin.api().request("POST",resetPath(target),reset(),409);
        admin.api().request("PUT","/admin/accounts/"+id+"/email",Map.of("currentPassword",TestApi.PASSWORD,"reason",REASON,"email","active-blocked@example.test"),409);
        assertFalse(target.api().get("/auth/me").get("passwordChangeRequired").asBoolean());
        assertTrue(target.api().get("/auth/me").get("pendingEmail").isNull());
        assertEquals(0,count("account_security_events","target_id",id));
    }

    @Test void replacementEmailCannotClaimOtherOwnerOrBypassTemporaryPasswordGate() throws Exception {
        var admin=user("0061",Account.Role.ADMIN); var target=user("0062",Account.Role.PASSENGER); var other=user("0063",Account.Role.PASSENGER);
        long id=target.account().getId();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var account=repository.lockById(other.account().getId()).orElseThrow(); account.requestEmail("taken-0063@example.test"); account.verifyEmail(Instant.now()); repository.saveAndFlush(account);
        });
        String path="/admin/accounts/"+id+"/email";
        admin.api().request("PUT",path,Map.of("currentPassword",TestApi.PASSWORD,"reason",REASON,"email","taken-0063@example.test"),409);
        assertTrue(target.api().get("/auth/me").get("pendingEmail").isNull());
        admin.api().request("POST",resetPath(target),reset(),200);
        admin.api().request("PUT",path,Map.of("currentPassword",TestApi.PASSWORD,"reason",REASON,"email","new-0062@example.test"),409);
        assertEquals(1,count("account_security_events","target_id",id));
        assertFalse(capture.links.containsKey("new-0062@example.test"));
    }

    @Test void previouslyAuthorizedInflightBookingAndQueueJoinCannotBypassReset() throws Exception {
        var admin=user("0071",Account.Role.ADMIN); var passenger=user("0072",Account.Role.PASSENGER); var driver=user("0073",Account.Role.DRIVER);
        admin.api().request("POST",resetPath(passenger),reset(),200);
        admin.api().request("POST",resetPath(driver),reset(),200);
        var booking=assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> trips.book(passenger.account(),"not-a-quote",false));
        var queue=assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> trips.join(driver.account(),null));
        assertEquals(403,booking.getStatusCode().value()); assertEquals(403,queue.getStatusCode().value());
        assertEquals(0,count("queue_entries","driver_id",driver.account().getId()));
    }

    @Test void recoveryDuplicateRequestsCannotRotateAgainOrRevealTemporaryPassword() throws Exception {
        var admin=user("0081",Account.Role.ADMIN); var target=user("0082",Account.Role.PASSENGER); var other=user("0083",Account.Role.DRIVER);
        String key=java.util.UUID.randomUUID().toString(),body=TestApi.JSON.writeValueAsString(reset());
        var initial=admin.api().send("POST",resetPath(target),body,true,Map.of("Idempotency-Key",key));
        assertEquals(200,initial.statusCode());
        String initialHash=repository.findById(target.account().getId()).orElseThrow().getPasswordHash();
        long revision=repository.findById(target.account().getId()).orElseThrow().getCredentialVersion();
        for (String path:java.util.List.of(resetPath(target),resetPath(other))) {
            var repeated=admin.api().send("POST",path,body,true,Map.of("Idempotency-Key",key));
            assertEquals(409,repeated.statusCode()); assertFalse(repeated.body().contains("temporaryPassword\""));
        }
        assertEquals(initialHash,repository.findById(target.account().getId()).orElseThrow().getPasswordHash());
        assertEquals(revision,repository.findById(target.account().getId()).orElseThrow().getCredentialVersion());
        assertEquals(1,count("account_security_events","target_id",target.account().getId()));
        assertEquals(0,count("account_security_events","target_id",other.account().getId()));
    }

    @Test void concurrentSameKeyResetCommitsOnlyOneRotationAndAuditEvent() throws Exception {
        var admin=user("0091",Account.Role.ADMIN); var target=user("0092",Account.Role.PASSENGER);
        String key=java.util.UUID.randomUUID().toString(),body=TestApi.JSON.writeValueAsString(reset());
        var start=new java.util.concurrent.CountDownLatch(1);
        admin.api().get("/auth/csrf");
        var executor=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Integer> task=()->{start.await();return admin.api().send("POST",resetPath(target),body,true,Map.of("Idempotency-Key",key)).statusCode();};
            var a=executor.submit(task); var b=executor.submit(task); start.countDown();
            var statuses=new java.util.ArrayList<>(java.util.List.of(a.get(30,java.util.concurrent.TimeUnit.SECONDS),b.get(30,java.util.concurrent.TimeUnit.SECONDS)));
            java.util.Collections.sort(statuses); assertEquals(java.util.List.of(200,409),statuses);
        } finally {executor.shutdownNow();}
        assertEquals(1,count("account_security_events","target_id",target.account().getId()));
        assertEquals(1,repository.findById(target.account().getId()).orElseThrow().getCredentialVersion());
    }

    @Test void missingMalformedAndFailedRequestsDoNotConsumeRecoveryKey() throws Exception {
        var admin=user("0101",Account.Role.ADMIN); var target=user("0102",Account.Role.PASSENGER);
        String body=TestApi.JSON.writeValueAsString(reset()),path=resetPath(target),key=java.util.UUID.randomUUID().toString();
        assertEquals(400,admin.api().send("POST",path,body,true,Map.of()).statusCode());
        assertEquals(400,admin.api().send("POST",path,body,true,Map.of("Idempotency-Key","not-a-uuid")).statusCode());
        assertEquals(400,admin.api().send("POST",path,TestApi.JSON.writeValueAsString(Map.of("currentPassword","wrong","reason",REASON)),true,Map.of("Idempotency-Key",key)).statusCode());
        assertEquals(0,count("account_security_events","target_id",target.account().getId()));
        assertEquals(200,admin.api().send("POST",path,body,true,Map.of("Idempotency-Key",key)).statusCode());
    }

    @Test void repeatedEmailRequestKeepsOneTokenAuditAndPendingAddress() throws Exception {
        var admin=user("0111",Account.Role.ADMIN); var target=user("0112",Account.Role.PASSENGER);
        String key=java.util.UUID.randomUUID().toString(),path="/admin/accounts/"+target.account().getId()+"/email";
        String body=TestApi.JSON.writeValueAsString(Map.of("currentPassword",TestApi.PASSWORD,"reason",REASON,"email","replay-0112@example.test"));
        assertEquals(200,admin.api().send("PUT",path,body,true,Map.of("Idempotency-Key",key)).statusCode());
        assertEquals(409,admin.api().send("PUT",path,body,true,Map.of("Idempotency-Key",key)).statusCode());
        String changed=TestApi.JSON.writeValueAsString(Map.of("currentPassword",TestApi.PASSWORD,"reason",REASON,"email","different-0112@example.test"));
        assertEquals(409,admin.api().send("PUT",path,changed,true,Map.of("Idempotency-Key",key)).statusCode());
        assertEquals("replay-0112@example.test",repository.findById(target.account().getId()).orElseThrow().getPendingEmail());
        assertEquals(1,count("account_email_tokens","account_id",target.account().getId()));
        assertEquals(1,count("account_security_events","target_id",target.account().getId()));
    }
}
