package com.trisikol.trisikol_backend.auth;

import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController @RequestMapping("/api/auth")
public class AccountEmailController {
    private final AccountEmailService emails;
    public AccountEmailController(AccountEmailService emails) { this.emails = emails; }
    public record Info(boolean available, boolean registrationRequiresEmail) {}
    public record Change(String email, String currentPassword) {}
    public record Address(String email) {}
    public record Token(String token) {}
    public record Reset(String token, String password) {}
    public record Message(String message) {}
    @GetMapping("/email-info") public Info info() { return new Info(emails.available(), emails.registrationRequiresEmail()); }
    @PutMapping("/email") @ResponseStatus(HttpStatus.ACCEPTED)
    public Message change(Principal user, @RequestBody Change input) {
        emails.change(user.getName(), input.email(), input.currentPassword()); return verificationMessage();
    }
    @PostMapping("/email/resend") @ResponseStatus(HttpStatus.ACCEPTED)
    public Message resend(Principal user) { emails.resend(user.getName()); return verificationMessage(); }
    @PostMapping("/email/verify") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(@RequestBody Token input) { emails.verify(input.token()); }
    @PostMapping("/email/forgot-password") @ResponseStatus(HttpStatus.ACCEPTED)
    public Message forgot(@RequestBody Address input) {
        // The same response for unknown/unverified addresses, cooldown and queue saturation.
        // Delivery-disabled and malformed-address responses are independent of account existence.
        try { emails.requestReset(input.email()); }
        catch (ResponseStatusException failure) {
            if (failure.getStatusCode().value() != 429 && failure.getStatusCode().value() != 503) throw failure;
            if (!emails.available()) throw failure;
        }
        return new Message("If an account has this verified email, a reset link will be sent. Check your inbox and spam folder; wait a minute before retrying.");
    }
    @PostMapping("/email/reset-password") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@RequestBody Reset input) { emails.reset(input.token(), input.password()); }
    private Message verificationMessage() { return new Message("Verification requested. Check your inbox and spam folder. Wait a minute before resending."); }
}
