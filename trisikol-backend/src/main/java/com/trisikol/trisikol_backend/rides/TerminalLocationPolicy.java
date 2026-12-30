package com.trisikol.trisikol_backend.rides;

import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class TerminalLocationPolicy {
    private TerminalLocationPolicy() {}
    static void validate(TripService.Position p, Terminal t, Instant now) {
        var fix = p == null ? null : new LocationFix(p.latitude(), p.longitude(), p.accuracy(), p.capturedAt());
        if (fix == null || !fix.isUsable(now, Duration.ofSeconds(30), Duration.ofSeconds(5), 50)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a fresh GPS reading with accuracy within 50 metres.");
        }
        if (fix.distanceToMetres(t.latitude.doubleValue(), t.longitude.doubleValue()) > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You must be within 100 metres of the terminal.");
        }
    }
}
