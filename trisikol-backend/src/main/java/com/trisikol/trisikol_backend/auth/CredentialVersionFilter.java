package com.trisikol.trisikol_backend.auth;

import java.io.IOException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Durable revocation check, including sessions created concurrently with a reset. */
public final class CredentialVersionFilter extends OncePerRequestFilter {
    private final AccountRepository accounts;
    public CredentialVersionFilter(AccountRepository accounts) { this.accounts = accounts; }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
            var account = accounts.findByMobile(principal.getUsername());
            if (account.isEmpty() || account.get().getCredentialVersion() != principal.getCredentialVersion()) {
                var session = request.getSession(false); if (session != null) session.invalidate();
                SecurityContextHolder.clearContext();
                response.setStatus(401); response.setContentType("application/json");
                response.getWriter().write("{\"message\":\"Your password changed. Please sign in again.\"}"); return;
            }
            if (account.get().isPasswordChangeRequired()) {
                var expiry = account.get().getTemporaryPasswordExpiresAt();
                if (expiry == null || !expiry.isAfter(java.time.Instant.now())) {
                    var session = request.getSession(false); if (session != null) session.invalidate();
                    SecurityContextHolder.clearContext(); response.setStatus(401); response.setContentType("application/json");
                    response.getWriter().write("{\"message\":\"Temporary password expired. Ask your administrator for another reset.\"}"); return;
                }
                String method = request.getMethod(), path = request.getServletPath();
                boolean allowed = ("GET".equals(method) && java.util.Set.of("/api/auth/me", "/api/auth/csrf").contains(path)) ||
                    ("POST".equals(method) && java.util.Set.of("/api/auth/password", "/api/auth/logout").contains(path));
                if (!allowed) {
                    response.setStatus(403); response.setContentType("application/json");
                    response.getWriter().write("{\"code\":\"PASSWORD_CHANGE_REQUIRED\",\"message\":\"Change your temporary password before using the application.\"}"); return;
                }
            }
            if (account.get().getRole() == Account.Role.PASSENGER && account.get().isEmailVerificationRequired() &&
                account.get().getVerifiedEmail() == null && "POST".equals(request.getMethod()) &&
                java.util.Set.of("/api/passenger/quotes", "/api/passenger/rides").contains(request.getServletPath())) {
                response.setStatus(403); response.setContentType("application/json");
                response.getWriter().write("{\"message\":\"Verify your email in Account settings before booking.\"}"); return;
            }
        }
        chain.doFilter(request, response);
    }
}
