package com.trisikol.trisikol_backend.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class AdminBootstrapTests {
    @Test void existingAdminExplicitlyReportsPasswordWasNotChanged(CapturedOutput output) {
        var repository = mock(AccountRepository.class); var accounts = mock(AccountService.class);
        when(repository.existsByRole(Account.Role.ADMIN)).thenReturn(true);
        var env = new MockEnvironment().withProperty("TRISIKOL_ADMIN_MOBILE", "09990000001")
            .withProperty("TRISIKOL_ADMIN_PASSWORD", "Fixture-not-to-be-logged!");
        new AdminBootstrap(env, repository, accounts).run(new DefaultApplicationArguments());
        verifyNoInteractions(accounts);
        assertTrue(output.getAll().contains("SKIPPED")); assertTrue(output.getAll().contains("NOT applied"));
        assertFalse(output.getAll().contains("Fixture-not-to-be-logged!"));
    }
    @Test void firstCreationIsReportedAndNeverLogsPassword(CapturedOutput output) {
        var repository = mock(AccountRepository.class); var accounts = mock(AccountService.class);
        var env = new MockEnvironment().withProperty("TRISIKOL_ADMIN_MOBILE", "09990000001")
            .withProperty("TRISIKOL_ADMIN_PASSWORD", "Fixture-not-to-be-logged!");
        new AdminBootstrap(env, repository, accounts).run(new DefaultApplicationArguments());
        verify(accounts).create("Administrator", "09990000001", "Fixture-not-to-be-logged!", Account.Role.ADMIN);
        assertTrue(output.getAll().contains("CREATED")); assertFalse(output.getAll().contains("Fixture-not-to-be-logged!"));
    }
    @Test void normalStartupDoesNotTriggerBootstrap() {
        var repository = mock(AccountRepository.class); var accounts = mock(AccountService.class);
        new AdminBootstrap(new MockEnvironment(), repository, accounts).run(new DefaultApplicationArguments());
        verifyNoInteractions(repository, accounts);
    }
    @Test void incompleteFirstAdminInputsFailClearlyWithoutCreatingAccounts() {
        var repository = mock(AccountRepository.class); var accounts = mock(AccountService.class);
        var env = new MockEnvironment().withProperty("TRISIKOL_ADMIN_MOBILE", "09990000001");
        assertThrows(IllegalStateException.class, () -> new AdminBootstrap(env, repository, accounts).run(new DefaultApplicationArguments()));
        verifyNoInteractions(accounts);
    }
}
