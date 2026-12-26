package com.trisikol.trisikol_backend.auth;

import java.sql.*;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;

class OwnerAccountMaintenanceTests {
    private Connection connection;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private static final String OLD = "Fixture-old-password-2026!";
    private static final String NEW = "Fixture-new-password-2026!";

    @BeforeEach void database() throws Exception {
        String url = "jdbc:h2:mem:owner-" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").loggers("slf4j").load().migrate();
        connection = DriverManager.getConnection(url, "sa", "");
    }
    @AfterEach void close() throws Exception { connection.close(); }
    private long create(String mobile, String role) throws Exception {
        try (var statement = connection.prepareStatement("INSERT INTO app_users (name, mobile, password_hash, role) VALUES ('Existing fixture', ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, mobile); statement.setString(2, passwords.encode(OLD)); statement.setString(3, role); statement.executeUpdate();
            try (var rows = statement.getGeneratedKeys()) { rows.next(); return rows.getLong(1); }
        }
    }
    private String hash(String mobile) throws Exception {
        try (var statement = connection.prepareStatement("SELECT password_hash FROM app_users WHERE mobile = ?")) {
            statement.setString(1, mobile); try (var rows = statement.executeQuery()) { assertTrue(rows.next()); return rows.getString(1); }
        }
    }
    private long scalar(String sql) throws Exception {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) { rows.next(); return rows.getLong(1); }
    }
    private List<OwnerAccountMaintenance.Outcome> setup() throws Exception {
        return OwnerAccountMaintenance.execute(connection, "setup-test-users", Map.of());
    }

    @Test void resetChangesOnlyTargetAdminAndClearsItsOutstandingCodes() throws Exception {
        long admin = create("09990000001", "ADMIN");
        long other = create("09990000002", "PASSENGER");
        String otherHash = hash("09990000002");
        try (var statement = connection.prepareStatement("INSERT INTO password_resets (token_hash, account_id, expires_at) VALUES (?, ?, CURRENT_TIMESTAMP)")) {
            statement.setString(1, "a".repeat(64)); statement.setLong(2, admin); statement.executeUpdate();
            statement.setString(1, "b".repeat(64)); statement.setLong(2, other); statement.executeUpdate();
        }
        var result = OwnerAccountMaintenance.execute(connection, "reset-admin", Map.of("mobile", "09990000001", "password", NEW));
        assertTrue(passwords.matches(NEW, hash("09990000001")));
        assertFalse(passwords.matches(OLD, hash("09990000001")));
        assertEquals(otherHash, hash("09990000002"));
        assertEquals(1, scalar("SELECT credential_version FROM app_users WHERE id = " + admin));
        assertEquals(0, scalar("SELECT COUNT(*) FROM password_resets WHERE account_id = " + admin));
        assertEquals(1, scalar("SELECT COUNT(*) FROM password_resets WHERE account_id = " + other));
        assertEquals(1, scalar("SELECT COUNT(*) FROM owner_account_events WHERE event_type = 'OWNER_ADMIN_PASSWORD_RESET'"));
        assertNull(result.get(0).newPassword());
        assertFalse(result.toString().contains(NEW));
    }

    @Test void resetNeverCreatesOrPromotesAnAccount() throws Exception {
        create("09990000002", "PASSENGER");
        for (String mobile : List.of("09990000002", "09990000999")) {
            assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.execute(connection, "reset-admin", Map.of("mobile", mobile, "password", NEW)));
        }
        assertEquals(1, scalar("SELECT COUNT(*) FROM app_users"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM app_users WHERE role = 'ADMIN'"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM owner_account_events"));
        assertTrue(passwords.matches(OLD, hash("09990000002")));
    }

    @Test void invalidInputsAreRejectedBeforeAnyWrite() throws Exception {
        create("09990000001", "ADMIN");
        for (String password : List.of("short", "x".repeat(73), "あ".repeat(25))) {
            assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.execute(connection, "reset-admin", Map.of("mobile", "09990000001", "password", password)));
        }
        assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.execute(connection, "reset-admin", Map.of("mobile", "09990000001' OR 1=1", "password", NEW)));
        assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.execute(connection, "unsafe-action", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.run("jdbc:h2:mem:not-cloud", new Properties(), "setup-test-users", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.run("jdbc:mysql://fixture.aivencloud.com:1234/trisikol", new Properties(), "setup-test-users", Map.of()));
        assertEquals(0, scalar("SELECT COUNT(*) FROM owner_account_events"));
        assertTrue(passwords.matches(OLD, hash("09990000001")));
    }

    @Test void setupCreatesThreeDifferentRolesHashedPasswordsAndDriverProfile() throws Exception {
        var result = setup();
        assertEquals(3, result.size());
        assertEquals(Set.of("ADMIN", "DRIVER", "PASSENGER"), new HashSet<>(result.stream().map(OwnerAccountMaintenance.Outcome::role).toList()));
        assertEquals(3, new HashSet<>(result.stream().map(OwnerAccountMaintenance.Outcome::newPassword).toList()).size());
        for (var account : result) {
            assertEquals("CREATED", account.status());
            assertTrue(passwords.matches(account.newPassword(), hash(account.mobile())));
            assertFalse(account.toString().contains(account.newPassword()));
        }
        assertEquals(3, scalar("SELECT COUNT(*) FROM portfolio_test_accounts"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM owner_account_events"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM driver_profiles WHERE terminal_id = 1 AND body_number = '' AND plate_number = ''"));
    }

    @Test void rerunningSetupPreservesPasswordsProfilesAndAuditHistory() throws Exception {
        var initial = setup();
        var before = new ArrayList<String>();
        for (var account : initial) before.add(hash(account.mobile()));
        var rerun = setup();
        for (int i = 0; i < rerun.size(); i++) {
            assertEquals(initial.get(i).id(), rerun.get(i).id());
            assertNull(rerun.get(i).newPassword());
            assertEquals(before.get(i), hash(rerun.get(i).mobile()));
            assertTrue(rerun.get(i).status().contains("UNCHANGED"));
        }
        assertEquals(3, scalar("SELECT COUNT(*) FROM app_users"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM owner_account_events"));
        assertEquals(0, scalar("SELECT SUM(credential_version) FROM app_users"));
    }

    @Test void occupiedUnmanagedMobileRollsBackAllEarlierCreates() throws Exception {
        create("09990000012", "PASSENGER");
        assertThrows(IllegalArgumentException.class, this::setup);
        assertEquals(1, scalar("SELECT COUNT(*) FROM app_users"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM portfolio_test_accounts"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM owner_account_events"));
        assertTrue(passwords.matches(OLD, hash("09990000012")));
    }

    @Test void explicitRotationChangesOnlyRegisteredTestPasswords() throws Exception {
        create("09990000001", "ADMIN"); create("09990000002", "PASSENGER");
        String adminHash = hash("09990000001"), passengerHash = hash("09990000002");
        var initial = setup();
        var rotated = OwnerAccountMaintenance.execute(connection, "reset-test-passwords", Map.of());
        for (int i = 0; i < initial.size(); i++) {
            assertEquals(initial.get(i).id(), rotated.get(i).id());
            assertFalse(passwords.matches(initial.get(i).newPassword(), hash(initial.get(i).mobile())));
            assertTrue(passwords.matches(rotated.get(i).newPassword(), hash(initial.get(i).mobile())));
        }
        assertEquals(adminHash, hash("09990000001")); assertEquals(passengerHash, hash("09990000002"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM app_users WHERE credential_version = 1"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM owner_account_events WHERE event_type = 'PORTFOLIO_TEST_PASSWORD_RESET'"));
    }

    @Test void rotationDoesNotAdoptExistingUnmanagedAccounts() throws Exception {
        create("09990000011", "ADMIN");
        assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.execute(connection, "reset-test-passwords", Map.of()));
        assertTrue(passwords.matches(OLD, hash("09990000011")));
        assertEquals(0, scalar("SELECT COUNT(*) FROM owner_account_events"));
    }

    @Test void corruptedRegistryRoleStopsRotationAndRollsBackEarlierChanges() throws Exception {
        var initial = setup();
        try (var statement = connection.createStatement()) { statement.executeUpdate("UPDATE app_users SET role = 'PASSENGER' WHERE mobile = '09990000012'"); }
        assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.execute(connection, "reset-test-passwords", Map.of()));
        assertTrue(passwords.matches(initial.get(0).newPassword(), hash(initial.get(0).mobile())));
        assertEquals(0, scalar("SELECT SUM(credential_version) FROM app_users"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM owner_account_events"));
    }

    @Test void listAdminsDoesNotWriteOrRevealPasswords() throws Exception {
        create("09990000001", "ADMIN"); create("09990000002", "PASSENGER");
        connection.setReadOnly(true);
        var result = OwnerAccountMaintenance.execute(connection, "list-admins", Map.of());
        assertEquals(1, result.size()); assertEquals("09990000001", result.get(0).mobile());
        assertNull(result.get(0).newPassword()); assertFalse(result.toString().contains(OLD));
        assertEquals(0, scalar("SELECT COUNT(*) FROM owner_account_events"));
    }

    private List<OwnerAccountMaintenance.Outcome> delete(String mobile) throws Exception {
        return OwnerAccountMaintenance.execute(connection, "delete-unused-passenger", Map.of("mobile", mobile));
    }

    @Test void deletionRemovesOnlyExactUnusedPassengerAndPrivateData() throws Exception {
        long target = create("09179999801", "PASSENGER");
        long other = create("09179999802", "PASSENGER");
        String unchanged = hash("09179999802");
        try (var statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO password_resets (token_hash, account_id, expires_at) VALUES ('" + "a".repeat(64) + "', " + target + ", CURRENT_TIMESTAMP)");
            statement.executeUpdate("INSERT INTO password_resets (token_hash, account_id, expires_at) VALUES ('" + "b".repeat(64) + "', " + other + ", CURRENT_TIMESTAMP)");
            statement.executeUpdate("INSERT INTO account_avatars (account_id,image_data) VALUES (" + target + ", X'01')");
            statement.executeUpdate("INSERT INTO account_email_tokens (token_hash,account_id,purpose,email_address,credential_version,created_at,expires_at) VALUES ('" + "c".repeat(64) + "', " + target + ", 'VERIFY', 'fixture@example.test', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        }
        var result = delete("09179999801");
        assertEquals("DELETED UNUSED ACCOUNT", result.get(0).status());
        assertEquals(0, scalar("SELECT COUNT(*) FROM app_users WHERE id=" + target));
        assertEquals(0, scalar("SELECT COUNT(*) FROM account_avatars WHERE account_id=" + target));
        assertEquals(0, scalar("SELECT COUNT(*) FROM account_email_tokens WHERE account_id=" + target));
        assertEquals(1, scalar("SELECT COUNT(*) FROM password_resets WHERE account_id=" + other));
        assertEquals(unchanged, hash("09179999802"));
        assertTrue(connection.getAutoCommit());
        assertTrue(delete("09179999801").get(0).status().contains("NOT FOUND"));
    }

    @Test void deletionRefusesNonPassengerMissingOrMalformedTarget() throws Exception {
        create("09179999801", "ADMIN"); create("09179999802", "DRIVER");
        for (String mobile : List.of("09179999801", "09179999802", "09179999801' OR 1=1", "", "0917")) {
            assertThrows(IllegalArgumentException.class, () -> delete(mobile));
        }
        assertThrows(IllegalArgumentException.class, () -> OwnerAccountMaintenance.execute(connection, "delete-unused-passenger", Map.of()));
        assertEquals(2, scalar("SELECT COUNT(*) FROM app_users"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM rides"));
    }

    @Test void deletionPreservesAuditManagedAndUnknownReferencesIncludingCascadeOnes() throws Exception {
        long target = create("09179999801", "PASSENGER");
        try (var statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE future_sensitive_data (account_id BIGINT REFERENCES app_users(id) ON DELETE CASCADE)");
            statement.executeUpdate("INSERT INTO future_sensitive_data VALUES (" + target + ")");
        }
        assertThrows(IllegalArgumentException.class, () -> delete("09179999801"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM future_sensitive_data"));
        try (var statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM future_sensitive_data");
            statement.executeUpdate("INSERT INTO owner_account_events (account_id,event_type,actor) VALUES (" + target + ", 'FIXTURE', 'FIXTURE')");
        }
        assertThrows(IllegalArgumentException.class, () -> delete("09179999801"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM owner_account_events"));
        try (var statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM owner_account_events");
            statement.executeUpdate("INSERT INTO portfolio_test_accounts (seed_key,account_id) VALUES ('FIXTURE', " + target + ")");
        }
        assertThrows(IllegalArgumentException.class, () -> delete("09179999801"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM app_users WHERE id=" + target));
        assertEquals(1, scalar("SELECT COUNT(*) FROM portfolio_test_accounts"));
    }

    @Test void deletionRefusesQuoteAndTripHistoryWithoutRemovingTokens() throws Exception {
        long target = create("09179999801", "PASSENGER");
        try (var statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO fare_quotes (id,owner_id,source,category,policy_id,pickup_lat,pickup_lng,dropoff_lat,dropoff_lng,pickup_label,dropoff_label,distance_km,raw_fare,discount_amount,matrix_fare,service_fee,total_fare,route_json,created_at,expires_at) SELECT 'fixture-quote', " + target + ", 'APP', 'REGULAR', id, 15,120,15.01,120.01,'Fixture pickup','Fixture dropoff',1,40,0,40,1,41,'[]',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP FROM fare_policies ORDER BY id LIMIT 1");
            statement.executeUpdate("INSERT INTO rides (quote_id,passenger_id,status,created_at,updated_at) VALUES ('fixture-quote'," + target + ",'CANCELLED',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
            statement.executeUpdate("INSERT INTO password_resets (token_hash,account_id,expires_at) VALUES ('" + "d".repeat(64) + "', " + target + ", CURRENT_TIMESTAMP)");
        }
        assertThrows(IllegalArgumentException.class, () -> delete("09179999801"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM app_users WHERE id=" + target));
        assertEquals(1, scalar("SELECT COUNT(*) FROM fare_quotes"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM rides"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM password_resets WHERE account_id=" + target));
    }
}
