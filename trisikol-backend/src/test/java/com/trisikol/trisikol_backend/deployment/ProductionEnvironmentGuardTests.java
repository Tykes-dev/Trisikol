package com.trisikol.trisikol_backend.deployment;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.env.*;
import org.springframework.core.io.ClassPathResource;
import static org.junit.jupiter.api.Assertions.*;

/** Configuration-only checks: no production database or email connection. */
class ProductionEnvironmentGuardTests {
    private StandardEnvironment environment(Map<String, Object> overrides) {
        var env = new StandardEnvironment(); env.setActiveProfiles("production");
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"), new ClassPathResource("application-production.yml"), new ClassPathResource("application-email.yml"));
        // Main application.yml is shadowed by test resources, so specify ddl mode explicitly below.
        env.getPropertySources().addFirst(new PropertiesPropertySource("yaml", yaml.getObject()));
        var settings = new HashMap<String, Object>(Map.of(
            "DB_HOST", "mysql.example.test", "DB_PORT", "27187", "DB_NAME", "trisikol", "DB_USERNAME", "synthetic",
            "DB_PASSWORD", "synthetic-only", "TRISIKOL_AIVEN_TRUSTSTORE_URL", "file:/synthetic.p12",
            "TRISIKOL_AIVEN_TRUSTSTORE_PASSWORD", "certificate-only", "TRISIKOL_PUBLIC_BASE_URL", "https://trisikol.example.test",
            "trisikol.email.enabled", "false"));
        settings.putAll(overrides);
        env.getPropertySources().addFirst(new MapPropertySource("synthetic", settings));
        return env;
    }
    private void check(StandardEnvironment env) { new ProductionEnvironmentGuard().postProcessEnvironment(env, null); }
    @Test void validHostedConfigurationKeepsSecureCookiesAndTls() {
        var env = environment(Map.of());
        assertDoesNotThrow(() -> check(env));
        assertEquals("0.0.0.0", env.getProperty("server.address"));
        assertEquals("none", env.getProperty("server.request.header.forwarded.strategy"));
        assertEquals("cookie", env.getProperty("server.servlet.session.tracking-modes"));
    }
    @Test void missingCredentialsAndInvalidDatabaseInputsFailClosed() {
        for (var entry : Map.of("DB_PASSWORD", "", "DB_HOST", "host?sslMode=DISABLED", "DB_NAME", "db?sslMode=DISABLED", "DB_PORT", "70000").entrySet()) {
            assertThrows(IllegalStateException.class, () -> check(environment(Map.of(entry.getKey(), entry.getValue()))));
        }
    }
    @Test void localOrCredentialBearingEmailOriginsAreRejected() {
        for (String origin : new String[]{"http://localhost:5176", "https://user:secret@example.test", "https://example.test/account", "https://example.test/?token=secret"}) {
            assertThrows(IllegalStateException.class, () -> check(environment(Map.of("TRISIKOL_PUBLIC_BASE_URL", origin))));
        }
    }
    @Test void insecureOverridesAndDestructiveMigrationsAreRejected() {
        for (var entry : Map.of("server.servlet.session.cookie.secure", "false", "server.servlet.session.cookie.http-only", "false",
            "trisikol.recovery.local-outbox", "true", "spring.flyway.clean-disabled", "false", "spring.flyway.baseline-on-migrate", "true",
            "spring.datasource.hikari.data-source-properties.sslMode", "REQUIRED", "spring.jpa.hibernate.ddl-auto", "update").entrySet()) {
            assertThrows(IllegalStateException.class, () -> check(environment(Map.of(entry.getKey(), entry.getValue()))));
        }
    }
    @Test void incompatibleProfilesAndUnconfiguredRealEmailAreRejected() {
        var env = environment(Map.of()); env.setActiveProfiles("production", "aiven-desktop");
        assertThrows(IllegalStateException.class, () -> check(env));
        assertThrows(IllegalStateException.class, () -> check(environment(Map.of("trisikol.email.enabled", "true", "SMTP_PASSWORD", ""))));
    }
    @Test void desktopStartupIsUnchanged() {
        var env = new StandardEnvironment(); env.setActiveProfiles("aiven-desktop");
        assertDoesNotThrow(() -> check(env));
    }
}
