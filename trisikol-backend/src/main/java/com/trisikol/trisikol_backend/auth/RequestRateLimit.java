package com.trisikol.trisikol_backend.auth;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** Bounded, single-instance fixed windows. Not a replacement for a shared deployment limiter. */
final class RequestRateLimit {
    private record Window(long starts, int count) {}
    private final Map<String, Window> attempts = new HashMap<>();
    private final LongSupplier milliseconds;
    RequestRateLimit() { this(() -> System.nanoTime() / 1_000_000); }
    RequestRateLimit(LongSupplier milliseconds) { this.milliseconds = milliseconds; }
    synchronized boolean allowed(String key) {
        long now = milliseconds.getAsLong();
        attempts.entrySet().removeIf(entry -> now - entry.getValue().starts() >= 900_000);
        Window window = attempts.get(key);
        if (window == null) {
            if (attempts.size() >= 10_000) return false;
            attempts.put(key, new Window(now, 1)); return true;
        }
        if (window.count() >= 30) return false;
        attempts.put(key, new Window(window.starts(), window.count() + 1)); return true;
    }
}
