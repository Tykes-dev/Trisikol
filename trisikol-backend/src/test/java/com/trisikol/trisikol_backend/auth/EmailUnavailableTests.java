package com.trisikol.trisikol_backend.auth;

import com.trisikol.test.TestApi;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:email-unavailable;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "trisikol.email.enabled=true", "trisikol.email.from="})
class EmailUnavailableTests {
    @Value("${local.server.port}") int port;
    @Autowired AccountRepository accounts;
    @Test void enabledButMisconfiguredEmailCannotCreateUnverifiedBypassAccounts() throws Exception {
        var api = new TestApi(port);
        var info = api.get("/auth/email-info");
        assertFalse(info.get("available").asBoolean()); assertTrue(info.get("registrationRequiresEmail").asBoolean());
        api.request("POST", "/auth/register", Map.of("name", "No bypass", "mobile", "09179999888", "password", TestApi.PASSWORD), 503);
        assertTrue(accounts.findByMobile("09179999888").isEmpty());
    }
}
