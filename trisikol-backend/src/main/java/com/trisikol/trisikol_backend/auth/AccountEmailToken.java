package com.trisikol.trisikol_backend.auth;

import jakarta.persistence.*;
import java.time.Instant;

@Entity @Table(name = "account_email_tokens")
public class AccountEmailToken {
    @Id @Column(length = 64) String tokenHash;
    @Column(nullable = false) Long accountId;
    @Column(nullable = false, length = 16) String purpose;
    @Column(nullable = false, length = 254) String emailAddress;
    @Column(nullable = false) long credentialVersion;
    @Column(nullable = false) Instant createdAt;
    @Column(nullable = false) Instant expiresAt;
    Instant usedAt;
    protected AccountEmailToken() {}
}
