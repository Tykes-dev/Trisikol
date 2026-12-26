package com.trisikol.trisikol_backend.auth;

import java.util.*;
import org.springframework.stereotype.Component;

/** Conservative per-instance portfolio sending budget. Never a provider billing guarantee. */
@Component
public class EmailSendBudget {
    private record Window(long start, long last, int count) {}
    private final Map<String, Window> recipients = new HashMap<>();
    private final java.util.function.LongSupplier milliseconds;
    private long dayStart;
    private int total;
    public EmailSendBudget() { this(() -> System.nanoTime() / 1_000_000); }
    EmailSendBudget(java.util.function.LongSupplier milliseconds) { this.milliseconds = milliseconds; dayStart = milliseconds.getAsLong(); }
    synchronized boolean reserve(String email) {
        long now = milliseconds.getAsLong();
        if (now - dayStart >= 86_400_000) { recipients.clear(); dayStart = now; total = 0; }
        String key = PasswordRecoveryService.digest(email);
        var window = recipients.get(key);
        if (total >= 50 || (window == null && recipients.size() >= 10_000) ||
            (window != null && (window.count() >= 5 || now - window.last() < 60_000))) return false;
        recipients.put(key, new Window(window == null ? now : window.start(), now, window == null ? 1 : window.count() + 1));
        total++; return true;
    }
}
