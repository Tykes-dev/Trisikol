package com.trisikol.trisikol_backend.auth;

import com.trisikol.test.TestApi;
import java.time.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = {
    com.trisikol.trisikol_backend.TrisikolBackendApplication.class, AccountEmailTests.Fixtures.class}, properties = {
    "spring.datasource.url=jdbc:h2:mem:email-tests;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
class AccountEmailTests {
    static class MutableClock extends Clock {
        final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-10-19T00:00:00Z"));
        void advance(long seconds) { now.updateAndGet(at -> at.plusSeconds(seconds)); }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now.get(); }
    }
    static class Capture implements AccountEmailDelivery {
        final Map<String, String> links = new ConcurrentHashMap<>();
        public boolean available() { return true; }
        public void send(String recipient, String purpose, String link) { links.put(recipient + purpose, link); }
        String token(String email, String purpose) throws Exception {
            for (int i=0; i<300 && !links.containsKey(email + purpose); i++) Thread.sleep(10);
            String link = links.get(email + purpose); assertNotNull(link, "Expected only the synthetic capture sender to receive a link.");
            assertTrue(link.startsWith("http://127.0.0.1:5176/account-email#purpose="));
            return link.substring(link.indexOf("&token=") + 7);
        }
    }
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false) static class Fixtures {
        @Bean @Primary Capture capture() { return new Capture(); }
        @Bean @Primary MutableClock testClock() { return new MutableClock(); }
        @Bean @Primary EmailSendBudget testBudget(MutableClock clock) { return new EmailSendBudget(clock::millis); }
    }
    @Value("${local.server.port}") int port;
    @Autowired AccountEmailService emails;
    @Autowired AccountService accounts;
    @Autowired AccountRepository repository;
    @Autowired AccountEmailTokenRepository tokens;
    @Autowired MutableClock clock;
    @Autowired Capture capture;
    @Autowired PlatformTransactionManager transactions;

    Account register(String suffix) { return emails.register("Email fixture", "0917999" + suffix, TestApi.PASSWORD, suffix + "@mail.example"); }
    void verify(String suffix) throws Exception { emails.verify(capture.token(suffix + "@mail.example", "VERIFY")); }
    void bad(Runnable action) { assertEquals(400, assertThrows(ResponseStatusException.class, action::run).getStatusCode().value()); }

    @Test void enabledSignupRequiresEmailAndBlocksBookingUntilExplicitConfirmation() throws Exception {
        var api = new TestApi(port);
        api.request("POST", "/auth/register", Map.of("name", "Email fixture", "mobile", "09179990001", "password", TestApi.PASSWORD), 400);
        var created = api.request("POST", "/auth/register", Map.of("name", "Email fixture", "mobile", "09179990001", "password", TestApi.PASSWORD,
            "email", "0001@mail.example", "emailVerificationRequired", false, "role", "ADMIN", "emailVerifiedAt", "2020-01-01T00:00:00Z"), 201);
        assertTrue(created.get("emailVerificationRequired").asBoolean()); assertTrue(created.get("email").isNull());
        assertEquals("PASSENGER", created.get("role").asText());
        assertEquals(204, api.login("09179990001", TestApi.PASSWORD));
        api.request("POST", "/passenger/quotes", Map.of(), 403);
        api.request("POST", "/passenger/rides", Map.of("quoteId", "no-such-quote"), 403);
        String token = capture.token("0001@mail.example", "VERIFY");
        assertEquals(403, api.send("POST", "/auth/email/verify", TestApi.JSON.writeValueAsString(Map.of("token", token)), false).statusCode());
        api.request("POST", "/auth/email/verify", Map.of("token", token), 204);
        var me = api.get("/auth/me"); assertEquals("0001@mail.example", me.get("email").asText());
        assertTrue(me.get("pendingEmail").isNull()); assertFalse(me.get("emailVerifiedAt").isNull());
        api.request("POST", "/auth/email/verify", Map.of("token", token), 400);
        api.request("POST", "/passenger/rides", Map.of("quoteId", "no-such-quote"), 400);
    }
    @Test void resetUsesVerifiedEmailAndRevokesExistingSessions() throws Exception {
        var owner = register("0002"); verify("0002"); clock.advance(61);
        var api = new TestApi(port); assertEquals(204, api.login(owner.getMobile(), TestApi.PASSWORD));
        var unknown = api.request("POST", "/auth/email/forgot-password", Map.of("email", "unknown@mail.example"), 202);
        var known = api.request("POST", "/auth/email/forgot-password", Map.of("email", "0002@mail.example"), 202);
        assertEquals(unknown, known);
        String raw = capture.token("0002@mail.example", "RESET");
        bad(() -> emails.verify(raw));
        var saved = tokens.findById(PasswordRecoveryService.digest(raw)).orElseThrow();
        assertNotEquals(raw, saved.tokenHash);
        api.request("POST", "/auth/email/reset-password", Map.of("token", raw, "password", "Changed-isolated-email-password!"), 204);
        api.request("GET", "/auth/me", null, 401);
        assertEquals(401, new TestApi(port).login(owner.getMobile(), TestApi.PASSWORD));
        assertEquals(204, new TestApi(port).login(owner.getMobile(), "Changed-isolated-email-password!"));
        bad(() -> emails.reset(raw, "Another-isolated-password!"));
        assertFalse(capture.links.containsKey("unknown@mail.exampleRESET"));
    }
    @Test void unverifiedEmailCannotRecoverAndTokenPurposeAndExpiryAreEnforced() throws Exception {
        register("0003"); String raw = capture.token("0003@mail.example", "VERIFY");
        clock.advance(61); emails.requestReset("0003@mail.example");
        assertFalse(capture.links.containsKey("0003@mail.exampleRESET"));
        bad(() -> emails.reset(raw, "Different-isolated-password!"));
        clock.advance(901); bad(() -> emails.verify(raw)); bad(() -> emails.verify("short"));
    }
    @Test void resendingInvalidatesOldVerificationAndCooldownIsEnforced() throws Exception {
        var account = register("0004"); String old = capture.token("0004@mail.example", "VERIFY");
        assertEquals(429, assertThrows(ResponseStatusException.class, () -> emails.resend(account.getMobile())).getStatusCode().value());
        clock.advance(61); capture.links.remove("0004@mail.exampleVERIFY"); emails.resend(account.getMobile());
        String next = capture.token("0004@mail.example", "VERIFY"); assertNotEquals(old, next);
        bad(() -> emails.verify(old)); emails.verify(next);
    }
    @Test void pendingChangePreservesOldRecoveryAndReplacementInvalidatesOldReset() throws Exception {
        var account = register("0005"); verify("0005"); clock.advance(61);
        bad(() -> emails.change(account.getMobile(), "replacement@mail.example", "wrong"));
        emails.change(account.getMobile(), "replacement@mail.example", TestApi.PASSWORD);
        assertEquals("0005@mail.example", repository.findById(account.getId()).orElseThrow().getVerifiedEmail());
        emails.requestReset("0005@mail.example"); String reset = capture.token("0005@mail.example", "RESET");
        emails.verify(capture.token("replacement@mail.example", "VERIFY"));
        bad(() -> emails.reset(reset, "Changed-isolated-password!"));
    }
    @Test void passwordChangeInvalidatesPreviouslyIssuedEmailLinks() throws Exception {
        var account = register("0006"); String raw = capture.token("0006@mail.example", "VERIFY");
        accounts.changePassword(account.getMobile(), TestApi.PASSWORD, "Changed-regular-password-2026!");
        bad(() -> emails.verify(raw));
    }
    @Test void verifiedEmailCannotBeClaimedByAnotherAccount() throws Exception {
        register("0007"); verify("0007"); clock.advance(61);
        var other = register("0008");
        clock.advance(61);
        capture.links.remove("0007@mail.exampleVERIFY");
        emails.change(other.getMobile(), "0007@mail.example", TestApi.PASSWORD);
        String raw = capture.token("0007@mail.example", "VERIFY");
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> emails.verify(raw)).getStatusCode().value());
        assertNull(repository.findById(other.getId()).orElseThrow().getVerifiedEmail());
    }
    @Test void rollbackDoesNotDispatchAnEmailOrLeaveAnAccount() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> { register("0009"); status.setRollbackOnly(); });
        assertTrue(repository.findByMobile("09179990009").isEmpty());
        assertFalse(capture.links.containsKey("0009@mail.exampleVERIFY"));
    }
    @Test void concurrentVerificationCanConsumeATokenOnlyOnce() throws Exception {
        register("0010"); String raw = capture.token("0010@mail.example", "VERIFY");
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> redeem = () -> {
                try { emails.verify(raw); return true; }
                catch (ResponseStatusException failure) { assertEquals(400, failure.getStatusCode().value()); return false; }
            };
            var first = pool.submit(redeem); var second = pool.submit(redeem);
            assertNotEquals(first.get(), second.get());
        } finally { pool.shutdownNow(); }
    }
}
