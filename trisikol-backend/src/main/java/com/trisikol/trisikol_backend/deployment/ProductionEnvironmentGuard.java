package com.trisikol.trisikol_backend.deployment;

import java.net.URI;
import java.util.Arrays;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/** Fail before bean creation/database migrations if hosted settings are unsafe. */
public final class ProductionEnvironmentGuard implements EnvironmentPostProcessor, Ordered {
    @Override public int getOrder() { return Ordered.LOWEST_PRECEDENCE; }
    @Override public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        if (!Arrays.asList(env.getActiveProfiles()).contains("production")) return;
        require(Arrays.stream(env.getActiveProfiles()).noneMatch(p -> p.equals("local") || p.equals("aiven-desktop")), "Do not combine production and desktop/local profiles.");
        for (String name : new String[]{"DB_HOST", "DB_PORT", "DB_NAME", "DB_USERNAME", "DB_PASSWORD",
                "TRISIKOL_AIVEN_TRUSTSTORE_URL", "TRISIKOL_AIVEN_TRUSTSTORE_PASSWORD", "TRISIKOL_PUBLIC_BASE_URL"}) {
            require(!env.getProperty(name, "").isBlank(), "Missing production setting: " + name);
        }
        require(env.getProperty("DB_HOST").matches("[A-Za-z0-9.-]+") && !env.getProperty("DB_HOST").contains(".."), "Invalid DB_HOST.");
        require(env.getProperty("DB_NAME").matches("[A-Za-z0-9_]+"), "Invalid DB_NAME.");
        try { int port = Integer.parseInt(env.getProperty("DB_PORT")); require(port > 0 && port <= 65535, "Invalid DB_PORT."); }
        catch (NumberFormatException error) { throw new IllegalStateException("Invalid DB_PORT."); }
        try {
            var origin = URI.create(env.getProperty("TRISIKOL_PUBLIC_BASE_URL"));
            require("https".equals(origin.getScheme()) && origin.getHost() != null && origin.getUserInfo() == null &&
                origin.getQuery() == null && origin.getFragment() == null && (origin.getPath().isEmpty() || origin.getPath().equals("/")) &&
                !java.util.Set.of("localhost", "127.0.0.1", "[::1]").contains(origin.getHost()), "Use the public HTTPS frontend origin for email links.");
        } catch (IllegalArgumentException error) { throw new IllegalStateException("Use the public HTTPS frontend origin for email links."); }
        require(env.getProperty("server.servlet.session.cookie.secure", Boolean.class, false), "Production requires secure session cookies.");
        require(env.getProperty("server.servlet.session.cookie.http-only", Boolean.class, false), "Production requires HttpOnly cookies.");
        require(!env.getProperty("trisikol.recovery.local-outbox", Boolean.class, false), "Local recovery outbox is forbidden in production.");
        require(env.getProperty("spring.flyway.clean-disabled", Boolean.class, false), "Production forbids Flyway clean.");
        require(!env.getProperty("spring.flyway.baseline-on-migrate", Boolean.class, true), "Production forbids automatic Flyway baseline.");
        require("VERIFY_IDENTITY".equals(env.getProperty("spring.datasource.hikari.data-source-properties.sslMode")), "Production requires verified database TLS.");
        String expectedUrl = "jdbc:mysql://" + env.getProperty("DB_HOST") + ":" + env.getProperty("DB_PORT") + "/" + env.getProperty("DB_NAME");
        require(expectedUrl.equals(env.getProperty("spring.datasource.url")), "Do not override the production database URL or add JDBC query parameters.");
        require(!env.getProperty("spring.datasource.hikari.data-source-properties.allowPublicKeyRetrieval", Boolean.class, true), "Public key retrieval must remain disabled.");
        require(!env.getProperty("spring.datasource.hikari.data-source-properties.fallbackToSystemTrustStore", Boolean.class, true), "Use the configured Aiven CA truststore.");
        require(env.getProperty("server.servlet.session.cookie.domain", "").isBlank(), "Use host-only cookies through the frontend API proxy.");
        require("validate".equals(env.getProperty("spring.jpa.hibernate.ddl-auto")), "Use migrations, not Hibernate schema changes.");
        if (env.getProperty("trisikol.email.enabled", Boolean.class, false)) {
            for (String name : new String[]{"SMTP_HOST", "SMTP_PORT", "SMTP_USERNAME", "SMTP_PASSWORD", "TRISIKOL_EMAIL_FROM"}) {
                require(!env.getProperty(name, "").isBlank(), "Missing email setting: " + name);
            }
            require(env.getProperty("spring.mail.properties[mail.smtp.starttls.required]", Boolean.class, false), "SMTP requires STARTTLS.");
            require(env.getProperty("spring.mail.properties[mail.smtp.ssl.checkserveridentity]", Boolean.class, false), "SMTP requires hostname verification.");
        }
    }
    private static void require(boolean valid, String message) { if (!valid) throw new IllegalStateException(message); }
}
