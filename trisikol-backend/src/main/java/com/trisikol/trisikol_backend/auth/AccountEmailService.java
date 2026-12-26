package com.trisikol.trisikol_backend.auth;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service @Transactional
public class AccountEmailService {
    private final AccountRepository accounts;
    private final AccountService accountService;
    private final AccountEmailTokenRepository tokens;
    private final AccountEmailDelivery delivery;
    private final EmailDispatch dispatch;
    private final EmailSendBudget budget;
    private final PasswordEncoder passwords;
    private final EntityManager entities;
    private final String baseUrl;
    private final java.time.Clock clock;
    private final boolean enabled;
    public AccountEmailService(AccountRepository accounts, AccountService accountService,
            AccountEmailTokenRepository tokens, AccountEmailDelivery delivery, EmailDispatch dispatch,
            EmailSendBudget budget, PasswordEncoder passwords, EntityManager entities, java.time.Clock clock,
            @Value("${trisikol.email.public-base-url:http://127.0.0.1:5176}") String baseUrl,
            @Value("${trisikol.email.enabled:false}") boolean enabled) {
        this.accounts=accounts; this.accountService=accountService; this.tokens=tokens; this.delivery=delivery;
        this.dispatch=dispatch; this.budget=budget; this.passwords=passwords; this.entities=entities;
        this.clock = clock;
        this.enabled = enabled;
        var uri = URI.create(baseUrl);
        boolean loopback = Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost() == null ? "" : uri.getHost());
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null ||
            !(uri.getPath().isEmpty() || uri.getPath().equals("/")) ||
            !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme()) && loopback)))
            throw new IllegalArgumentException("Email public base URL must be an HTTPS origin (HTTP only for loopback).");
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }
    public boolean available() { return delivery.available(); }
    public boolean registrationRequiresEmail() { return enabled || available(); }
    static String email(String value) {
        String clean = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (clean.length() > 254 || !clean.matches("[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?\\.[a-z]{2,63}") ||
                clean.substring(0, clean.indexOf('@')).length() > 64)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a valid email address.");
        return clean;
    }
    private void requireDelivery() {
        if (!available()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email delivery is disabled. No email was sent.");
    }
    public Account register(String name, String mobile, String password, String email) {
        if (!registrationRequiresEmail() && (email == null || email.isBlank())) return accountService.create(name, mobile, password, Account.Role.PASSENGER);
        requireDelivery(); String address = email(email);
        var account = accountService.create(name, mobile, password, Account.Role.PASSENGER);
        account.requireEmailVerification(); account.requestEmail(address); accounts.saveAndFlush(account);
        issue(account, "VERIFY", address); return account;
    }
    public void change(String mobile, String address, String currentPassword) {
        requireDelivery(); address = email(address);
        var account = accounts.lockByMobile(mobile).orElseThrow();
        if (currentPassword == null || currentPassword.length() > 72 || currentPassword.getBytes(StandardCharsets.UTF_8).length > 72 ||
            !passwords.matches(currentPassword, account.getPasswordHash()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Your current password is incorrect.");
        if (address.equals(account.getVerifiedEmail())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That email is already verified.");
        account.requestEmail(address); accounts.saveAndFlush(account); issue(account, "VERIFY", address);
    }
    public void resend(String mobile) {
        requireDelivery(); var account = accounts.lockByMobile(mobile).orElseThrow();
        if (account.getPendingEmail() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add an email address first.");
        issue(account, "VERIFY", account.getPendingEmail());
    }
    // Caller must hold the target account lock and have reauthenticated an administrator.
    void requestByAdministrator(Account account, String address) {
        requireDelivery(); address = email(address);
        if (address.equals(account.getVerifiedEmail())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That email is already verified.");
        if (accounts.findByVerifiedEmail(address).filter(owner -> !owner.getId().equals(account.getId())).isPresent())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This email cannot be used for this account.");
        account.requestEmail(address); accounts.saveAndFlush(account); issue(account, "VERIFY", address);
    }
    public void requestReset(String address) {
        requireDelivery(); address = email(address);
        // Apply the same recipient/global budget before checking existence. Controller always returns 202.
        if (!budget.reserve(address)) return;
        var owner = accounts.findByVerifiedEmail(address);
        if (owner.isEmpty()) return;
        var account = accounts.lockByMobile(owner.get().getMobile()).orElseThrow(); entities.refresh(account);
        if (!address.equals(account.getVerifiedEmail())) return;
        issueReserved(account, "RESET", address);
    }
    private void issue(Account account, String purpose, String address) {
        if (!budget.reserve(address)) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Wait at least a minute before requesting another email. Daily sending limits also apply.");
        issueReserved(account, purpose, address);
    }
    private void issueReserved(Account account, String purpose, String address) {
        var old = tokens.findByAccountIdAndPurpose(account.getId(), purpose);
        if (old.isPresent() && old.get().createdAt.plusSeconds(60).isAfter(clock.instant()))
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Wait a minute before requesting another email.");
        tokens.deleteByAccountIdAndPurpose(account.getId(), purpose); tokens.flush();
        byte[] random = new byte[32]; new SecureRandom().nextBytes(random);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        var token = new AccountEmailToken(); token.tokenHash = PasswordRecoveryService.digest(raw);
        token.accountId = account.getId(); token.purpose = purpose; token.emailAddress = address;
        token.credentialVersion = account.getCredentialVersion(); token.createdAt = clock.instant(); token.expiresAt = token.createdAt.plusSeconds(900);
        tokens.saveAndFlush(token);
        dispatch.enqueue(address, purpose, baseUrl + "/account-email#purpose=" + purpose.toLowerCase(Locale.ROOT) + "&token=" + raw);
    }
    public void verify(String raw) { redeem(raw, "VERIFY", null); }
    public void reset(String raw, String password) {
        if (password == null || password.length() < 12 || password.length() > 72 || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use at least 12 password characters (maximum 72 UTF-8 bytes).");
        redeem(raw, "RESET", password);
    }
    private void redeem(String raw, String purpose, String password) {
        if (raw == null || !raw.matches("[A-Za-z0-9_-]{43}")) throw invalid();
        String hash = PasswordRecoveryService.digest(raw);
        var candidate = tokens.findById(hash).orElseThrow(AccountEmailService::invalid);
        var owner = accounts.findById(candidate.accountId).orElseThrow(AccountEmailService::invalid);
        var account = accounts.lockByMobile(owner.getMobile()).orElseThrow(AccountEmailService::invalid);
        var token = tokens.lockByHash(hash).orElseThrow(AccountEmailService::invalid);
        entities.refresh(account); entities.refresh(token);
        if (!purpose.equals(token.purpose) || token.usedAt != null || !token.expiresAt.isAfter(clock.instant()) ||
            token.credentialVersion != account.getCredentialVersion()) throw invalid();
        if ("VERIFY".equals(purpose)) {
            if (!token.emailAddress.equals(account.getPendingEmail())) throw invalid();
            var existing = accounts.findByVerifiedEmail(token.emailAddress);
            if (existing.isPresent() && !existing.get().getId().equals(account.getId()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This email cannot be used for this account.");
            account.verifyEmail(clock.instant());
        } else {
            if (!token.emailAddress.equals(account.getVerifiedEmail())) throw invalid();
            account.resetPassword(passwords.encode(password));
        }
        token.usedAt = clock.instant(); accounts.saveAndFlush(account); tokens.saveAndFlush(token);
    }
    private static ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.BAD_REQUEST, "This link is invalid, expired or already used. Request a new link."); }
}
