package com.trisikol.trisikol_backend.auth;

import jakarta.persistence.*;

@Entity
@Table(name = "app_users")
public class Account {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String name;
    @Column(nullable = false, unique = true, length = 11)
    private String mobile;
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;
    @Column(name = "credential_version", nullable = false)
    private long credentialVersion;
    private java.time.Instant avatarUpdatedAt;
    @Column(length = 254) private String verifiedEmail;
    @Column(length = 254) private String pendingEmail;
    private java.time.Instant emailVerifiedAt;
    @Column(nullable = false) private boolean emailVerificationRequired;
    @Column(nullable = false) private boolean passwordChangeRequired;
    private java.time.Instant temporaryPasswordExpiresAt;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16)
    private Role role;

    protected Account() {}
    public Account(String name, String mobile, String passwordHash, Role role) {
        this.name = name; this.mobile = mobile; this.passwordHash = passwordHash; this.role = role;
    }
    public Long getId() { return id; }
    public String getName() { return name; }
    public String getVerifiedEmail() { return verifiedEmail; }
    public String getPendingEmail() { return pendingEmail; }
    public java.time.Instant getEmailVerifiedAt() { return emailVerifiedAt; }
    public boolean isEmailVerificationRequired() { return emailVerificationRequired; }
    void requestEmail(String email) { pendingEmail = email; }
    void requireEmailVerification() { emailVerificationRequired = true; }
    void verifyEmail(java.time.Instant at) { verifiedEmail = pendingEmail; pendingEmail = null; emailVerifiedAt = at; }
    public java.time.Instant getAvatarUpdatedAt() { return avatarUpdatedAt; }
    void avatarChanged(java.time.Instant at) { avatarUpdatedAt = at; }
    void rename(String name) { this.name = name; }
    public String getMobile() { return mobile; }
    public String getPasswordHash() { return passwordHash; }
    public long getCredentialVersion() { return credentialVersion; }
    void resetPassword(String hash) { passwordHash = hash; credentialVersion++; passwordChangeRequired = false; temporaryPasswordExpiresAt = null; }
    void requirePasswordChange(java.time.Instant expiresAt) { passwordChangeRequired = true; temporaryPasswordExpiresAt = expiresAt; }
    public boolean isPasswordChangeRequired() { return passwordChangeRequired; }
    public java.time.Instant getTemporaryPasswordExpiresAt() { return temporaryPasswordExpiresAt; }
    public Role getRole() { return role; }
    public enum Role { PASSENGER, DRIVER, ADMIN }
}
