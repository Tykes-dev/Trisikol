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
        require(Arrays.stream(env.getActiveProfiles()).noneMatch(p -> p.equals("local") || p.endsWith("-desktop")), "Do not combine production and desktop/local profiles.");
        for (String name : new String[]{"NEON_HOST", "NEON_DATABASE", "NEON_ROLE", "NEON_PASSWORD", "TRISIKOL_PUBLIC_BASE_URL"}) {
            require(!env.getProperty(name, "").isBlank(), "Missing production setting: " + name);
        }
        String host = env.getProperty("NEON_HOST");
        require(host.matches("^ep-[a-z0-9-]+(\\.[a-z0-9-]+)+\\.neon\\.tech$") && !host.contains("-pooler."), "Use a direct Neon hostname.");
        require(env.getProperty("NEON_DATABASE").matches("[A-Za-z0-9_-]+"), "Invalid NEON_DATABASE.");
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
        String expectedUrl = "jdbc:postgresql://" + host + ":5432/" + env.getProperty("NEON_DATABASE")
            + "?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory&connectTimeout=15&socketTimeout=30";
        require(expectedUrl.equals(env.getProperty("spring.datasource.url")), "Production requires the configured Neon URL with verified TLS.");
        require("classpath:db/postgresql".equals(env.getProperty("spring.flyway.locations")), "Use the PostgreSQL migrations.");
        require(env.getProperty("spring.flyway.url", "").isBlank(), "Flyway must use the application datasource.");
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
