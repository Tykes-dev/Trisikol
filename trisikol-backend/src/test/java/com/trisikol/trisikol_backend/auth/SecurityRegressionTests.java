package com.trisikol.trisikol_backend.auth;

import com.trisikol.test.TestApi;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:security-regressions;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
class SecurityRegressionTests {
    @org.springframework.test.context.DynamicPropertySource
    static void disposableMysql(org.springframework.test.context.DynamicPropertyRegistry properties) {
        com.trisikol.test.DisposableMysql.register(properties);
    }
    @Value("${local.server.port}") int port;
    @Autowired AccountService accounts;
    @Autowired AccountRepository repository;

    @Test void injectionStyleCredentialsCannotSignInOrModifyAccounts() throws Exception {
        var account = accounts.create("Security fixture", "09179990001", TestApi.PASSWORD, Account.Role.PASSENGER);
        long before = repository.count();
        for (String attack : new String[]{"' OR '1'='1' --", "admin'--", "'; DROP TABLE app_users; --"}) {
            var api = new TestApi(port);
            assertEquals(401, api.login(attack, TestApi.PASSWORD));
            assertEquals(401, api.login(account.getMobile(), attack));
            api.request("GET", "/auth/me", null, 401);
        }
        assertEquals(before, repository.count());
        assertEquals(Account.Role.PASSENGER, repository.findById(account.getId()).orElseThrow().getRole());
        assertEquals(204, new TestApi(port).login(account.getMobile(), TestApi.PASSWORD));
    }
    @Test void oversizedAsciiAndUtf8PasswordsFailWithoutServerErrors() throws Exception {
        accounts.create("Long password fixture", "09179990002", TestApi.PASSWORD, Account.Role.PASSENGER);
        var api = new TestApi(port);
        assertEquals(401, api.login("09179990002", "a".repeat(73)));
        assertEquals(401, api.login("09179990002", "é".repeat(37)));
        api.request("GET", "/auth/me", null, 401);
    }
    @Test void loginStillRequiresCsrfAndAccountResponsesDoNotExposeCredentials() throws Exception {
        accounts.create("CSRF fixture", "09179990003", TestApi.PASSWORD, Account.Role.PASSENGER);
        var api = new TestApi(port);
        assertEquals(403, api.send("POST", "/auth/login", "mobile=09179990003&password=" + TestApi.PASSWORD, false).statusCode());
        assertEquals(204, api.login("09179990003", TestApi.PASSWORD));
        var me = api.get("/auth/me");
        for (String field : new String[]{"password", "passwordHash", "credentialVersion"}) assertFalse(me.has(field));
        api.request("POST", "/admin/drivers", Map.of("name", "Attempted driver", "mobile", "09178889999", "password", TestApi.PASSWORD), 403);
        assertTrue(repository.findByMobile("09178889999").isEmpty());
    }
    @Test void profileLimitIsEnforcedInRealFilterChainWithoutBlockingLogin() throws Exception {
        var owner = TestApi.create(accounts, port, Account.Role.PASSENGER, "09179990004");
        for (int i = 0; i < 31; i++) {
            var response = owner.api().avatar(new byte[]{1, 2, 3}, true);
            assertEquals(i < 30 ? 400 : 429, response.statusCode());
            if (i == 30) assertEquals("900", response.headers().firstValue("Retry-After").orElseThrow());
        }
        assertEquals(204, new TestApi(port).login(owner.account().getMobile(), TestApi.PASSWORD));
    }
}
