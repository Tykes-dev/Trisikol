package com.trisikol.ui;

import com.trisikol.trisikol_backend.TrisikolBackendApplication;
import com.trisikol.trisikol_backend.auth.*;
import java.nio.file.*;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.*;

/** Explicit, test-classpath-only fake-email preview. No cloud database or SMTP. */
public class EmailUiTestServer {
    public static void main(String[] args) {
        new SpringApplicationBuilder(TrisikolBackendApplication.class, Fixtures.class).run(
            "--server.port=8083", "--server.address=127.0.0.1",
            "--spring.datasource.url=jdbc:h2:mem:email-ui;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
            "--spring.datasource.username=sa", "--spring.datasource.password=",
            "--spring.jpa.hibernate.ddl-auto=validate", "--server.servlet.session.cookie.secure=false",
            "--trisikol.email.enabled=false", "--trisikol.email.public-base-url=http://localhost:5181",
            "--trisikol.recovery.local-outbox=false", "--trisikol.dispatch.require-location=false",
            "--TRISIKOL_ADMIN_MOBILE=", "--TRISIKOL_ADMIN_PASSWORD=");
    }
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {
        @Bean @Primary AccountEmailDelivery capture() {
            return new AccountEmailDelivery() {
                public boolean available() { return true; }
                public void send(String recipient, String purpose, String link) {
                    try {
                        var folder = Path.of("../artifacts/email-ui"); Files.createDirectories(folder);
                        Files.writeString(folder.resolve(purpose.toLowerCase(java.util.Locale.ROOT) + "-link.txt"), link);
                    } catch (java.io.IOException error) { throw new IllegalStateException("Cannot save synthetic UI link."); }
                }
            };
        }
        @Bean ApplicationRunner emailFixture(AccountEmailService emails) {
            return args -> emails.register("Email UI Passenger", "09179999111", "Email-ui-only-password-2026!", "passenger@mail.example");
        }
    }
}
