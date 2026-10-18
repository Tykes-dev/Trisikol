package com.trisikol.trisikol_backend.auth;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class AdminBootstrap implements ApplicationRunner {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AdminBootstrap.class);
    private final Environment env;
    private final AccountRepository repository;
    private final AccountService accounts;
    public AdminBootstrap(Environment env, AccountRepository repository, AccountService accounts) {
        this.env = env; this.repository = repository; this.accounts = accounts;
    }
    @Override public void run(ApplicationArguments args) {
        String mobile = env.getProperty("TRISIKOL_ADMIN_MOBILE", "");
        String password = env.getProperty("TRISIKOL_ADMIN_PASSWORD", "");
        if (mobile.isBlank() && password.isBlank()) return;
        if (repository.existsByRole(Account.Role.ADMIN)) {
            log.warn("Admin bootstrap SKIPPED: an administrator already exists. The supplied password was NOT applied. " +
                "Use scripts/manage-aiven-accounts.ps1 -Action ListAdmins or -Action ResetAdmin for owner recovery.");
            return;
        }
        if (mobile.isBlank() || password.isBlank()) {
            throw new IllegalStateException("First-admin setup requires both a mobile and an app password. Neither credential was logged.");
        }
        accounts.create("Administrator", mobile, password, Account.Role.ADMIN);
        log.info("First administrator CREATED. Sign in with the app credentials entered at the bootstrap prompts, not the Aiven database password.");
    }
}
