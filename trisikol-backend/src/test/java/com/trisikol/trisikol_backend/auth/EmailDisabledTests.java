package com.trisikol.trisikol_backend.auth;

import com.trisikol.test.TestApi;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:email-disabled;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "trisikol.email.enabled=false"})
class EmailDisabledTests {
    @Value("${local.server.port}") int port;
    @Autowired AccountService accounts;
    @Autowired AccountEmailTokenRepository tokens;
    @Test void disabledEmailSendsNothingAndDoesNotLockExistingAccounts() throws Exception {
        var owner = TestApi.create(accounts, port, Account.Role.PASSENGER, "09179999000");
        assertFalse(owner.api().get("/auth/email-info").get("available").asBoolean());
        assertFalse(owner.api().get("/auth/me").get("emailVerificationRequired").asBoolean());
        owner.api().request("PUT", "/auth/email", Map.of("email", "test@mail.example", "currentPassword", TestApi.PASSWORD), 503);
        owner.api().request("POST", "/auth/email/forgot-password", Map.of("email", "test@mail.example"), 503);
        assertEquals(0, tokens.count());
    }
}
