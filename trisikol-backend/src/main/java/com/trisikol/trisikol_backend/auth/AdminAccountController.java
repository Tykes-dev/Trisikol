package com.trisikol.trisikol_backend.auth;

import java.security.Principal;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/admin/accounts")
public class AdminAccountController {
    private final AdminAccountService service;
    public AdminAccountController(AdminAccountService service) { this.service=service; }
    public record Reset(String currentPassword, String reason) { @Override public String toString() { return "Reset[redacted]"; } }
    public record Email(String currentPassword, String reason, String email) { @Override public String toString() { return "Email[redacted]"; } }
    @GetMapping public AdminAccountService.Page list(Principal actor, @RequestParam(defaultValue="") String search,
            @RequestParam(defaultValue="ALL") String role, @RequestParam(defaultValue="0") int page) {
        return service.list(actor.getName(), search, role, page);
    }
    @PostMapping("/{id}/reset-password") public AdminAccountService.TemporaryPassword reset(Principal actor, @PathVariable Long id, @RequestBody Reset input,
            @RequestHeader(value="Idempotency-Key", required=false) String requestKey) {
        if (input == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Provide recovery details.");
        return service.reset(actor.getName(), id, input.currentPassword(), input.reason(), requestKey);
    }
    @PutMapping("/{id}/email") public AccountService.View email(Principal actor, @PathVariable Long id, @RequestBody Email input,
            @RequestHeader(value="Idempotency-Key", required=false) String requestKey) {
        if (input == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Provide recovery details.");
        return service.email(actor.getName(), id, input.currentPassword(), input.reason(), input.email(), requestKey);
    }
    @GetMapping("/{id}/security-events") public java.util.List<AccountSecurityEvent.View> events(Principal actor, @PathVariable Long id) { return service.history(actor.getName(), id); }
}
