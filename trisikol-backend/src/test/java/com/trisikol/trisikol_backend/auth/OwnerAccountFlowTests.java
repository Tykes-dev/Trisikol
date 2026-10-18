package com.trisikol.trisikol_backend.auth;

import com.trisikol.test.TestApi;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:owner-http-tests;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "server.servlet.session.cookie.secure=false"
})
class OwnerAccountFlowTests {
    @Value("${local.server.port}") int port;
    @Autowired AccountService accounts;
    @Autowired DataSource source;

    @Test void runtimeProofRequiresAuthenticationAndDoesNotExposeConnectionDetails() throws Exception {
        var browser = new TestApi(port);
        assertEquals(401, browser.send("GET", "/auth/runtime", null, false).statusCode());
        accounts.create("Runtime fixture", "09990000072", TestApi.PASSWORD, Account.Role.PASSENGER);
        assertEquals(204, browser.login("09990000072", TestApi.PASSWORD));
        var runtime = browser.get("/auth/runtime");
        assertEquals("H2", runtime.get("databaseEngine").asText());
        assertFalse(runtime.get("cloudDatabase").asBoolean());
        assertEquals(3, runtime.size());
        assertEquals(runtime.get("instanceId"), browser.get("/auth/runtime").get("instanceId"));
        assertDoesNotThrow(() -> java.util.UUID.fromString(runtime.get("instanceId").asText()));
    }

    @Test void ownerResetRevokesOldHttpSessionAndAllowsOnlyTheNewPassword() throws Exception {
        accounts.create("Recovery fixture admin", "09990000071", TestApi.PASSWORD, Account.Role.ADMIN);
        var oldBrowser = new TestApi(port);
        assertEquals(204, oldBrowser.login("09990000071", TestApi.PASSWORD));
        assertEquals("ADMIN", oldBrowser.get("/auth/me").get("role").asText());
        String replacement = "New-owner-fixture-password!";
        try (var connection = source.getConnection()) {
            OwnerAccountMaintenance.execute(connection, "reset-admin", Map.of("mobile", "09990000071", "password", replacement));
        }
        assertEquals(401, oldBrowser.send("GET", "/auth/me", null, false).statusCode());
        var newBrowser = new TestApi(port);
        assertEquals(401, newBrowser.login("09990000071", TestApi.PASSWORD));
        assertEquals(204, newBrowser.login("09990000071", replacement));
        assertEquals("ADMIN", newBrowser.get("/admin/profile").get("role").asText());
        assertEquals(403, newBrowser.send("GET", "/driver/profile", null, false).statusCode());
    }

    @Test void managedAccountsCanLoginWithOnlyTheirAssignedRoleAndRerunsPreserveSessions() throws Exception {
        java.util.List<OwnerAccountMaintenance.Outcome> created;
        try (var connection = source.getConnection()) { created = OwnerAccountMaintenance.execute(connection, "setup-test-users", Map.of()); }
        for (var account : created) {
            assertNotNull(account.newPassword());
            var browser = new TestApi(port);
            assertEquals(204, browser.login(account.mobile(), account.newPassword()));
            assertEquals(account.role(), browser.get("/auth/me").get("role").asText());
            for (String role : new String[]{"admin", "driver", "passenger"}) {
                int expected = role.equalsIgnoreCase(account.role()) ? 200 : 403;
                assertEquals(expected, browser.send("GET", "/" + role + "/profile", null, false).statusCode());
            }
            try (var connection = source.getConnection()) {
                var existing = OwnerAccountMaintenance.execute(connection, "setup-test-users", Map.of());
                assertTrue(existing.stream().allMatch(value -> value.newPassword() == null));
            }
            assertEquals(200, browser.send("GET", "/auth/me", null, false).statusCode());
            browser.request("POST", "/auth/logout", null, 204);
        }
    }
}
