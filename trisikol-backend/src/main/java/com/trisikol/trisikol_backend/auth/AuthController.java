package com.trisikol.trisikol_backend.auth;

import java.security.Principal;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final String instanceId = java.util.UUID.randomUUID().toString();
    private final AccountService accounts;
    private final javax.sql.DataSource source;
    private final AccountEmailService emails;
    public AuthController(AccountService accounts, javax.sql.DataSource source, AccountEmailService emails) { this.accounts = accounts; this.source = source; this.emails = emails; }

    @GetMapping("/auth/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
    }
    // No client-supplied role is used: public registration always creates passengers.
    public record Registration(String name, String mobile, String password, String email) {}
    @PostMapping("/auth/register") @ResponseStatus(HttpStatus.CREATED)
    public AccountService.View register(@RequestBody Registration input) {
        return AccountService.View.of(emails.register(input.name(), input.mobile(), input.password(), input.email()));
    }
    @GetMapping("/auth/me")
    public AccountService.View me(Principal principal) {
        return AccountService.View.of(accounts.current(principal.getName()));
    }
    // Authenticated opaque boot marker: proves an actual restart without exposing host/configuration.
    @GetMapping("/auth/runtime")
    public Map<String, Object> runtime() {
        try (var connection = source.getConnection()) {
            var metadata = connection.getMetaData();
            String engine = metadata.getDatabaseProductName();
            String url = metadata.getURL();
            boolean cloud = "MySQL".equals(engine) && url != null &&
                url.matches("^jdbc:mysql://[A-Za-z0-9.-]+\\.aivencloud\\.com:[0-9]+/trisikol(?:\\?.*)?$");
            return Map.of("instanceId", instanceId, "databaseEngine", engine, "cloudDatabase", cloud);
        } catch (java.sql.SQLException failure) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Runtime verification is unavailable.");
        }
    }
    public record ProfileInput(String name) {}
    @PutMapping("/auth/profile")
    public AccountService.View profile(Principal principal, @RequestBody ProfileInput input) {
        return accounts.rename(principal.getName(), input.name());
    }
    @PostMapping("/admin/drivers") @ResponseStatus(HttpStatus.CREATED)
    public AccountService.View driver(@RequestBody Registration input) {
        return AccountService.View.of(accounts.create(input.name(), input.mobile(), input.password(), Account.Role.DRIVER));
    }
    // Small protected resources to verify role enforcement before booking APIs exist.
    @GetMapping({"/passenger/profile", "/driver/profile", "/admin/profile"})
    public AccountService.View profile(Principal principal) { return me(principal); }
}
