package com.trisikol.trisikol_backend.auth;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;

class SecurityRateLimitTests {
    MockHttpServletRequest request(String method, String path, String address, String user) {
        var request = new MockHttpServletRequest(method, path);
        request.setServletPath(path); request.setRemoteAddr(address);
        if (user != null) request.setUserPrincipal(() -> user);
        return request;
    }
    @Test void profileActivityCannotExhaustLoginQuota() throws Exception {
        var auth = new AuthRateLimitFilter();
        for (int i = 0; i < 35; i++) {
            var response = new MockHttpServletResponse();
            auth.doFilter(request("PUT", "/api/auth/avatar", "test-peer", "test-user"), response, (r,s) -> {});
            assertEquals(200, response.getStatus());
        }
        var response = new MockHttpServletResponse();
        auth.doFilter(request("POST", "/api/auth/login", "test-peer", null), response, (r,s) -> {});
        assertEquals(200, response.getStatus());
    }
    @Test void sameProfileCannotBypassLimitByChangingPeerAddresses() throws Exception {
        var profile = new ProfileRateLimitFilter(); var calls = new AtomicInteger();
        for (int i = 0; i < 31; i++) {
            String path = i % 2 == 0 ? "/api/auth/avatar" : "/api/auth/password";
            var response = new MockHttpServletResponse();
            profile.doFilter(request(i % 2 == 0 ? "PUT" : "POST", path, "peer-" + i, "same-user"), response, (r,s) -> calls.incrementAndGet());
            if (i == 30) { assertEquals(429, response.getStatus()); assertEquals("900", response.getHeader("Retry-After")); }
        }
        assertEquals(30, calls.get());
    }
    @Test void peerLimitStillAppliesAcrossDifferentProfiles() throws Exception {
        var profile = new ProfileRateLimitFilter();
        for (int i = 0; i < 31; i++) {
            var response = new MockHttpServletResponse();
            profile.doFilter(request("PUT", "/api/auth/avatar", "shared-peer", "user-" + i), response, (r,s) -> {});
            if (i == 30) assertEquals(429, response.getStatus());
        }
    }
    @Test void forgedForwardingHeadersDoNotBypassAuthenticationLimit() throws Exception {
        var filter = new AuthRateLimitFilter();
        for (int i = 0; i < 31; i++) {
            var request = request("POST", "/api/auth/login", "actual-peer", null);
            request.addHeader("X-Forwarded-For", "forged-" + i);
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (r,s) -> {});
            if (i == 30) assertEquals(429, response.getStatus());
        }
    }
    @Test void windowExpiresAtFifteenMinutesWithoutSleeping() {
        var clock = new AtomicLong(); var limit = new RequestRateLimit(clock::get);
        for (int i = 0; i < 30; i++) assertTrue(limit.allowed("peer"));
        assertFalse(limit.allowed("peer")); clock.set(899_999); assertFalse(limit.allowed("peer"));
        clock.set(900_000); assertTrue(limit.allowed("peer"));
    }
    @Test void parallelRequestsCannotOverspendTheQuota() {
        var limit = new RequestRateLimit(); var allowed = new AtomicInteger();
        IntStream.range(0, 100).parallel().forEach(i -> { if (limit.allowed("peer")) allowed.incrementAndGet(); });
        assertEquals(30, allowed.get());
    }
}
