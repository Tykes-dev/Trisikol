package com.trisikol.trisikol_backend.deployment;

import com.trisikol.test.TestApi;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:health-tests;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
class HealthControllerTests {
    @Value("${local.server.port}") int port;
    @Test void publicReadinessReturnsOnlyStatusAndIsNotCacheable() throws Exception {
        var api = new TestApi(port);
        var response = api.send("GET", "/health", null, false);
        assertEquals(200, response.statusCode());
        assertEquals("{\"status\":\"UP\"}", response.body());
        assertTrue(response.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        assertEquals(401, api.send("GET", "/admin/accounts", null, false).statusCode());
        assertEquals(403, api.send("POST", "/health", null, false).statusCode());
    }
    @Test void databaseFailureReturnsGenericUnavailableWithoutExceptionDetails() {
        var source = new DriverManagerDataSource("jdbc:missing-driver:synthetic-private-detail", "synthetic", "synthetic");
        var response = new HealthController(new JdbcTemplate(source)).health();
        assertEquals(503, response.getStatusCode().value());
        assertEquals(java.util.Map.of("status", "DOWN"), response.getBody());
    }
}
