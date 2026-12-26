package com.trisikol.trisikol_backend.auth;

import java.util.concurrent.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.*;

/** Ephemeral bounded queue, dispatched only after commit; no bearer links in logs or files. */
@Component
public class EmailDispatch {
    private final AccountEmailDelivery delivery;
    private final Semaphore slots = new Semaphore(50);
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "account-email"); thread.setDaemon(true); return thread;
    });
    public EmailDispatch(AccountEmailDelivery delivery) { this.delivery = delivery; }
    public void enqueue(String email, String purpose, String link) {
        if (!slots.tryAcquire()) throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Email requests are busy. Try again later.");
        var synchronization = new TransactionSynchronization() {
            @Override public void afterCommit() {
                try { worker.execute(() -> {
                    try { delivery.send(email, purpose, link); }
                    catch (RuntimeException failure) {
                        // Never log SMTP exception text: it can contain recipient/server details or bearer links.
                        org.slf4j.LoggerFactory.getLogger(EmailDispatch.class).warn("Account email delivery failed; request a new link after the cooldown.");
                    } finally { slots.release(); }
                }); } catch (RejectedExecutionException closed) { slots.release(); }
            }
            @Override public void afterCompletion(int status) { if (status != STATUS_COMMITTED) slots.release(); }
        };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { slots.release(); throw new IllegalStateException("Email dispatch requires a transaction."); }
        TransactionSynchronizationManager.registerSynchronization(synchronization);
    }
    @jakarta.annotation.PreDestroy void close() { worker.shutdownNow(); }
}
