package com.trisikol.trisikol_backend.auth;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.trisikol.trisikol_backend.rides.TerminalRepository;

/** Administrator-assisted recovery only; no role/mobile edits or verification bypass. */
@Service @Transactional
public class AdminAccountService {
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final AccountSecurityEventRepository events;
    private final AccountEmailService emails;
    private final TerminalRepository terminals;
    private final JdbcTemplate jdbc;
    public AdminAccountService(AccountRepository accounts, PasswordEncoder passwords, AccountSecurityEventRepository events,
            AccountEmailService emails, TerminalRepository terminals, JdbcTemplate jdbc) {
        this.accounts=accounts; this.passwords=passwords; this.events=events; this.emails=emails; this.terminals=terminals; this.jdbc=jdbc;
    }
    public record Page(List<AccountService.View> accounts, int page, boolean hasNext) {}
    public record TemporaryPassword(Long accountId, String temporaryPassword, Instant expiresAt) {
        @Override public String toString() { return "TemporaryPassword[accountId=" + accountId + ", password redacted]"; }
    }
    @Transactional(readOnly = true)
    public Page list(String actor, String search, String role, int page) {
        administrator(actor, null, false);
        if (search == null || search.length() > 100 || page < 0 || page > 4000) throw bad("Use a search of at most 100 characters and a valid page.");
        List<Account.Role> roles = switch (role) {
            case "ALL" -> List.of(Account.Role.PASSENGER, Account.Role.DRIVER);
            case "PASSENGER" -> List.of(Account.Role.PASSENGER);
            case "DRIVER" -> List.of(Account.Role.DRIVER);
            default -> throw bad("Choose passenger, driver or all managed accounts.");
        };
        var found = accounts.searchManaged(roles, search.strip(), PageRequest.of(page, 25));
        return new Page(found.stream().map(AccountService.View::of).toList(), page, found.hasNext());
    }
    public TemporaryPassword reset(String actor, Long id, String currentPassword, String reason, String requestKey) {
        terminals.lockDispatch();
        var admin = administrator(actor, currentPassword, true); reason = reason(reason);
        requestKey = requestKey(requestKey);
        rejectRepeatedRequest(admin.getId(), requestKey);
        var target = target(id); requireNoActiveTrip(target);
        if (jdbc.update("DELETE FROM queue_entries WHERE driver_id = ?", id) > 0)
            events.save(new AccountSecurityEvent(admin.getId(), id, "ADMIN_RECOVERY_QUEUE_REMOVED", reason, Instant.now()));
        byte[] bytes = new byte[18]; new SecureRandom().nextBytes(bytes);
        String temporary = "Tk-" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) + "!"; Arrays.fill(bytes, (byte)0);
        Instant expires = Instant.now().plusSeconds(1800);
        target.resetPassword(passwords.encode(temporary)); target.requirePasswordChange(expires); accounts.saveAndFlush(target);
        jdbc.update("DELETE FROM password_resets WHERE account_id = ?", id);
        jdbc.update("DELETE FROM account_email_tokens WHERE account_id = ?", id);
        events.saveAndFlush(new AccountSecurityEvent(admin.getId(), id, "ADMIN_PASSWORD_RESET", reason, Instant.now()).withRequestKey(requestKey));
        return new TemporaryPassword(id, temporary, expires);
    }
    public AccountService.View email(String actor, Long id, String currentPassword, String reason, String address, String requestKey) {
        terminals.lockDispatch();
        var admin = administrator(actor, currentPassword, true); reason = reason(reason);
        requestKey = requestKey(requestKey);
        rejectRepeatedRequest(admin.getId(), requestKey);
        var target = target(id); requireIdle(target);
        if (target.isPasswordChangeRequired()) throw new ResponseStatusException(HttpStatus.CONFLICT, "The user must change their temporary password before an email replacement.");
        emails.requestByAdministrator(target, address);
        events.saveAndFlush(new AccountSecurityEvent(admin.getId(), id, "ADMIN_EMAIL_REQUESTED", reason, Instant.now()).withRequestKey(requestKey));
        return AccountService.View.of(target);
    }
    @Transactional(readOnly = true)
    public List<AccountSecurityEvent.View> history(String actor, Long id) {
        administrator(actor, null, false);
        var account = accounts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found."));
        if (account.getRole() == Account.Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator accounts are not managed here.");
        return events.findTop50ByTargetIdOrderByIdDesc(id).stream().map(AccountSecurityEvent::view).toList();
    }
    private Account administrator(String mobile, String current, boolean reauthenticate) {
        var account = (reauthenticate ? accounts.lockByMobile(mobile) : accounts.findByMobile(mobile))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (account.getRole() != Account.Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (reauthenticate && (current == null || current.getBytes(StandardCharsets.UTF_8).length > 72 || !passwords.matches(current, account.getPasswordHash()))) throw bad("Your administrator password is incorrect.");
        return account;
    }
    private Account target(Long id) {
        if (id == null || id <= 0) throw bad("Choose a valid target account.");
        var account = accounts.lockById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found."));
        if (account.getRole() == Account.Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator accounts cannot be reset here.");
        return account;
    }
    private void requireIdle(Account account) {
        requireNoActiveTrip(account);
        Long queued = jdbc.queryForObject("SELECT COUNT(*) FROM queue_entries WHERE driver_id = ?", Long.class, account.getId());
        if (queued != null && queued > 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Leave the driver queue before replacing the recovery email.");
    }
    private void requireNoActiveTrip(Account account) {
        Long active = jdbc.queryForObject("SELECT COUNT(*) FROM rides WHERE (passenger_id = ? OR driver_id = ?) AND status IN ('REQUESTED','OFFERED','ACCEPTED','IN_PROGRESS')", Long.class, account.getId(), account.getId());
        if (active != null && active > 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Finish/cancel active trips before account recovery.");
    }
    private static String reason(String reason) {
        if (reason == null || reason.strip().length() < 10 || reason.strip().length() > 250 || reason.chars().anyMatch(Character::isISOControl)) throw bad("Record an identity-check/recovery reason of 10–250 characters, without passwords, tokens or private documents.");
        return reason.strip();
    }
    private static String requestKey(String key) {
        if (key == null || !key.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"))
            throw bad("Provide a valid Idempotency-Key UUID for this recovery request.");
        return key;
    }
    private void rejectRepeatedRequest(Long actor, String key) {
        // The dispatch lock serializes writes; a locking read also sees commits made
        // while this transaction waited under MySQL's repeatable-read isolation.
        if (events.lockRequest(actor, key).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT,
            "This recovery request was already processed. No additional changes were made. Review recovery history; a temporary password is shown only in the original response.");
    }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
