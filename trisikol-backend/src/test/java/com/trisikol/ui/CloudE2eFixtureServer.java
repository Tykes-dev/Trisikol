package com.trisikol.ui;

import com.trisikol.trisikol_backend.TrisikolBackendApplication;
import com.trisikol.trisikol_backend.auth.*;
import com.trisikol.trisikol_backend.rides.RoadRouting;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.*;

/** Test-classpath only. Fixed isolated file database; never uses local or cloud application data. */
public class CloudE2eFixtureServer {
    public static void main(String[] args) throws Exception {
        String run = System.getenv("TRISIKOL_E2E_FIXTURE_ID");
        if (run == null || !run.matches("[a-f0-9]{32}")) throw new IllegalArgumentException("Isolated fixture ID required.");
        var context = new SpringApplicationBuilder(TrisikolBackendApplication.class, Fixtures.class).run(
            "--server.port=8081", "--server.address=127.0.0.1",
            "--spring.datasource.url=jdbc:h2:file:../artifacts/cloud-e2e/fixture-" + run + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE",
            "--spring.datasource.username=sa", "--spring.datasource.password=",
            "--spring.jpa.hibernate.ddl-auto=validate", "--server.servlet.session.cookie.secure=false",
            "--trisikol.dispatch.require-location=false", "--trisikol.recovery.local-outbox=false",
            "--TRISIKOL_ADMIN_MOBILE=", "--TRISIKOL_ADMIN_PASSWORD=");
        // Closing the owner's redirected input shuts down Spring/H2 cleanly for restart verification.
        System.in.read();
        context.close();
    }
    @Configuration(proxyBeanMethods = false)
    static class Fixtures {
        @Bean @Primary RoadRouting fixtureRoute() {
            return (from, to) -> new RoadRouting.Route(new BigDecimal("1.956"),
                List.of(List.of(from.lat(), from.lng()), List.of(to.lat(), to.lng())));
        }
        @Bean ApplicationRunner fixtureAdmin(AccountRepository repository, AccountService accounts) {
            return args -> {
                if (repository.findByMobile("09990000011").isEmpty())
                    accounts.create("Isolated E2E admin", "09990000011", "Isolated-e2e-only-password!", Account.Role.ADMIN);
                if (repository.findByMobile("09990000013").isEmpty())
                    accounts.create("Isolated E2E passenger", "09990000013", "Isolated-e2e-only-password!", Account.Role.PASSENGER);
            };
        }
    }
}
