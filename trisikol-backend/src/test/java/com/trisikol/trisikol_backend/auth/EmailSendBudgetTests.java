package com.trisikol.trisikol_backend.auth;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmailSendBudgetTests {
    @Test void cooldownAndRecipientDailyCapDoNotResetWithResends() {
        var time = new AtomicLong(); var budget = new EmailSendBudget(time::get);
        assertTrue(budget.reserve("test@mail.example")); assertFalse(budget.reserve("test@mail.example"));
        for (int i=0; i<4; i++) { time.addAndGet(60_000); assertTrue(budget.reserve("test@mail.example")); }
        time.addAndGet(60_000); assertFalse(budget.reserve("test@mail.example"));
        time.set(86_400_000); assertTrue(budget.reserve("test@mail.example"));
    }
    @Test void globalDailyCapAppliesAcrossRecipients() {
        var budget = new EmailSendBudget(() -> 0);
        for (int i=0; i<50; i++) assertTrue(budget.reserve("synthetic" + i + "@mail.example"));
        assertFalse(budget.reserve("another@mail.example"));
    }
    @Test void emailValidationRejectsHeadersAndOversizedAddresses() {
        assertEquals("test@mail.example", AccountEmailService.email(" Test@mail.example "));
        for (String address : new String[]{"bad", "test@mail.example\r\nBcc:other@mail.example", "x".repeat(65)+"@mail.example"})
            assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> AccountEmailService.email(address));
    }
}
