package com.trisikol.trisikol_backend.auth;

import java.io.IOException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;

/** Single-instance abuse guard; replace with a shared gateway limiter when scaling. */
public class AuthRateLimitFilter extends OncePerRequestFilter {
    private final RequestRateLimit attempts = new RequestRateLimit();
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        boolean authPost = "POST".equals(request.getMethod()) &&
            java.util.Set.of("/api/auth/login", "/api/auth/register", "/api/auth/forgot-password", "/api/auth/reset-password",
                "/api/auth/email/forgot-password", "/api/auth/email/reset-password", "/api/auth/email/verify").contains(request.getServletPath());
        if (authPost && !attempts.allowed(request.getRemoteAddr())) {
            response.setStatus(429); response.setHeader("Retry-After", "900");
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Too many attempts. Try again in 15 minutes.\"}"); return;
        }
        chain.doFilter(request, response);
    }
}
