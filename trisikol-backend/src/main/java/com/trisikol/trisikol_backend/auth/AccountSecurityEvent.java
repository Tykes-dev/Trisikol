package com.trisikol.trisikol_backend.auth;

import jakarta.persistence.*;
import java.time.Instant;

@Entity @Table(name = "account_security_events")
public class AccountSecurityEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long actorId;
    @Column(nullable = false) private Long targetId;
    @Column(nullable = false, length = 40) private String eventType;
    @Column(nullable = false, length = 250) private String reason;
    @Column(nullable = false) private Instant occurredAt;
    @Column(length = 36) private String requestKey;
    protected AccountSecurityEvent() {}
    AccountSecurityEvent(Long actorId, Long targetId, String eventType, String reason, Instant occurredAt) {
        this.actorId=actorId; this.targetId=targetId; this.eventType=eventType; this.reason=reason; this.occurredAt=occurredAt;
    }
    public record View(Long id, Long actorId, Long targetId, String eventType, String reason, Instant occurredAt) {}
    View view() { return new View(id, actorId, targetId, eventType, reason, occurredAt); }
    AccountSecurityEvent withRequestKey(String key) { requestKey = key; return this; }
}
