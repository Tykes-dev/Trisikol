package com.trisikol.trisikol_backend.auth;

import java.io.IOException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;

/** Runs after authorization, so anonymous uploads cannot consume a user's profile allowance. */
public class ProfileRateLimitFilter extends OncePerRequestFilter {
    private final RequestRateLimit addresses = new RequestRateLimit();
    private final RequestRateLimit accounts = new RequestRateLimit();
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean password = "POST".equals(request.getMethod()) && "/api/auth/password".equals(request.getServletPath());
        boolean avatar = "PUT".equals(request.getMethod()) && "/api/auth/avatar".equals(request.getServletPath());
        boolean email = ("PUT".equals(request.getMethod()) && "/api/auth/email".equals(request.getServletPath())) ||
            ("POST".equals(request.getMethod()) && "/api/auth/email/resend".equals(request.getServletPath()));
        boolean adminRecovery = ("POST".equals(request.getMethod()) || "PUT".equals(request.getMethod())) &&
            request.getServletPath().matches("/api/admin/accounts/[0-9]+/(reset-password|email)");
        if ((password || avatar || email || adminRecovery) && request.getUserPrincipal() != null &&
                (!addresses.allowed(request.getRemoteAddr()) || !accounts.allowed(request.getUserPrincipal().getName()))) {
            response.setStatus(429); response.setHeader("Retry-After", "900");
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Too many profile updates. Try again in 15 minutes.\"}"); return;
        }
        chain.doFilter(request, response);
    }
}
