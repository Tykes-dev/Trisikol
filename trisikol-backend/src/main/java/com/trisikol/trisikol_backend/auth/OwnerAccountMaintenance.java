package com.trisikol.trisikol_backend.auth;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.*;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Explicit database-owner CLI utility. Not a Spring bean/controller or startup hook. */
public final class OwnerAccountMaintenance {
    private static final BCryptPasswordEncoder PASSWORDS = new BCryptPasswordEncoder(12);
    private static final SecureRandom RANDOM = new SecureRandom();
    record Seed(String key, String mobile, String name, String role) {}
    static final List<Seed> SEEDS = List.of(
        new Seed("ADMIN_V1", "09990000011", "Portfolio Test Administrator", "ADMIN"),
        new Seed("DRIVER_V1", "09990000012", "Portfolio Test Driver", "DRIVER"),
        new Seed("PASSENGER_V1", "09990000013", "Portfolio Test Passenger", "PASSENGER"));

    public record Outcome(long id, String mobile, String role, String status, String newPassword) {
        @Override public String toString() { return role + " " + mobile + " " + status + " [password redacted]"; }
    }
    private record Saved(long id, String mobile, String role) {}
    private OwnerAccountMaintenance() {}

    /** Called only by the CA-verified, password-prompted local launcher. */
    public static void run(String url, Properties properties, String action, Map<String, String> inputs) throws Exception {
        validateAction(action, inputs);
        if (!url.startsWith("jdbc:mysql://") || !url.endsWith("/trisikol")
                || !"VERIFY_IDENTITY".equals(properties.getProperty("sslMode"))) {
            throw new IllegalArgumentException("Owner commands require the verified Aiven trisikol connection.");
        }
        var source = new DriverManagerDataSource();
        source.setUrl(url); source.setConnectionProperties(properties);
        try {
            if (!"list-admins".equals(action)) {
                // Additive migrations only. Never clean, repair, baseline or start the web server.
                Flyway.configure().dataSource(source).cleanDisabled(true).baselineOnMigrate(false).loggers("slf4j").load().migrate();
            }
            List<Outcome> outcomes;
            try (var connection = source.getConnection()) {
                if ("list-admins".equals(action)) connection.setReadOnly(true);
                outcomes = execute(connection, action, inputs);
            }
            // Print only after the complete operation committed. Do not save credentials to disk.
            if (outcomes.isEmpty()) System.out.println("No administrator accounts found. Use first-admin bootstrap, not a reset.");
            for (var outcome : outcomes) {
                System.out.println(outcome.role() + " | " + outcome.mobile() + " | " + outcome.status());
                if (outcome.newPassword() != null) System.out.println("New test APP password (copy now): " + outcome.newPassword());
            }
            if ("reset-admin".equals(action) || "reset-test-passwords".equals(action)) {
                System.out.println("Old sessions and outstanding reset codes for the changed accounts are no longer valid. Sign in again.");
            }
            if (action.contains("test")) System.out.println("Test driver vehicle details are not fabricated. Register a demo vehicle/TODA in the admin UI before queueing.");
            System.out.println("Owner operation completed. No trip records, fares or unrelated passwords were changed.");
        } finally { source.setConnectionProperties(new Properties()); }
    }

    static void validateAction(String action, Map<String, String> inputs) {
        if (!Set.of("list-admins", "reset-admin", "setup-test-users", "reset-test-passwords").contains(action)) {
            throw new IllegalArgumentException("Unknown owner account operation.");
        }
        if ("reset-admin".equals(action)) {
            String mobile = inputs.get("mobile"), password = inputs.get("password");
            if (mobile == null || !mobile.matches("09[0-9]{9}")) throw new IllegalArgumentException("Use the exact existing administrator's 11-digit 09 mobile.");
            if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new IllegalArgumentException("Use a new app password with 12+ characters and at most 72 UTF-8 bytes.");
            }
        }
    }

    static List<Outcome> execute(Connection connection, String action, Map<String, String> inputs) throws Exception {
        validateAction(action, inputs);
        if ("list-admins".equals(action)) {
            var result = new ArrayList<Outcome>();
            try (var statement = connection.prepareStatement("SELECT id, mobile, role FROM app_users WHERE role = 'ADMIN' ORDER BY id");
                    var rows = statement.executeQuery()) {
                while (rows.next()) result.add(new Outcome(rows.getLong(1), rows.getString(2), rows.getString(3), "EXISTS (password not shown)", null));
            }
            return result;
        }
        if (!connection.getAutoCommit()) throw new IllegalArgumentException("Owner commands require their own transaction.");
        connection.setAutoCommit(false);
        try {
            List<Outcome> result;
            if ("reset-admin".equals(action)) result = List.of(resetAdmin(connection, inputs.get("mobile"), inputs.get("password")));
            else result = testUsers(connection, "reset-test-passwords".equals(action));
            connection.commit();
            return result;
        } catch (Exception error) {
            connection.rollback(); throw error;
        } finally { connection.setAutoCommit(true); }
    }

    private static Saved find(Connection connection, String mobile) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT id, mobile, role FROM app_users WHERE mobile = ? FOR UPDATE")) {
            statement.setString(1, mobile);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? new Saved(rows.getLong(1), rows.getString(2), rows.getString(3)) : null;
            }
        }
    }

    private static Outcome resetAdmin(Connection connection, String mobile, String password) throws SQLException {
        Saved account = find(connection, mobile);
        if (account == null || !"ADMIN".equals(account.role())) {
            throw new IllegalArgumentException("That mobile is not an existing administrator. Use ListAdmins first; no account was created or promoted.");
        }
        changePassword(connection, account.id(), password);
        event(connection, account.id(), "OWNER_ADMIN_PASSWORD_RESET");
        return new Outcome(account.id(), mobile, "ADMIN", "PASSWORD RESET (new password not printed)", null);
    }

    private static List<Outcome> testUsers(Connection connection, boolean rotate) throws SQLException {
        var outcomes = new ArrayList<Outcome>();
        for (var seed : SEEDS) {
            Long managedId = null;
            try (var statement = connection.prepareStatement("SELECT account_id FROM portfolio_test_accounts WHERE seed_key = ?")) {
                statement.setString(1, seed.key());
                try (var rows = statement.executeQuery()) { if (rows.next()) managedId = rows.getLong(1); }
            }
            Saved account = find(connection, seed.mobile());
            if (managedId != null) {
                if (account == null || account.id() != managedId || !seed.role().equals(account.role())) {
                    throw new IllegalArgumentException("Managed test account identity/role mismatch. Nothing was committed; review the registry.");
                }
                if (!rotate) {
                    outcomes.add(new Outcome(account.id(), seed.mobile(), seed.role(), "EXISTS; password UNCHANGED", null));
                    continue;
                }
                String password = randomPassword(seed.role());
                changePassword(connection, account.id(), password);
                event(connection, account.id(), "PORTFOLIO_TEST_PASSWORD_RESET");
                outcomes.add(new Outcome(account.id(), seed.mobile(), seed.role(), "TEST PASSWORD RESET", password));
                continue;
            }
            if (rotate) throw new IllegalArgumentException("All three managed test accounts must already exist. Run SetupTestUsers first; no passwords were changed.");
            if (account != null) throw new IllegalArgumentException("A reserved test mobile is already occupied by an unmanaged account. No existing account was adopted, changed or promoted.");
            String password = randomPassword(seed.role());
            long id;
            try (var statement = connection.prepareStatement(
                    "INSERT INTO app_users (name, mobile, password_hash, role, credential_version) VALUES (?, ?, ?, ?, 0)", Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, seed.name()); statement.setString(2, seed.mobile());
                statement.setString(3, PASSWORDS.encode(password)); statement.setString(4, seed.role());
                statement.executeUpdate();
                try (var keys = statement.getGeneratedKeys()) { if (!keys.next()) throw new SQLException("Account id not returned"); id = keys.getLong(1); }
            }
            if ("DRIVER".equals(seed.role())) {
                try (var statement = connection.prepareStatement("INSERT INTO driver_profiles (account_id, terminal_id) VALUES (?, 1)")) {
                    statement.setLong(1, id); statement.executeUpdate();
                }
            }
            try (var statement = connection.prepareStatement("INSERT INTO portfolio_test_accounts (seed_key, account_id) VALUES (?, ?)")) {
                statement.setString(1, seed.key()); statement.setLong(2, id); statement.executeUpdate();
            }
            event(connection, id, "PORTFOLIO_TEST_ACCOUNT_CREATED");
            outcomes.add(new Outcome(id, seed.mobile(), seed.role(), "CREATED", password));
        }
        return outcomes;
    }

    private static void changePassword(Connection connection, long id, String password) throws SQLException {
        try (var statement = connection.prepareStatement("UPDATE app_users SET password_hash = ?, credential_version = credential_version + 1 WHERE id = ?")) {
            statement.setString(1, PASSWORDS.encode(password)); statement.setLong(2, id);
            if (statement.executeUpdate() != 1) throw new SQLException("Account update did not affect exactly one row");
        }
        try (var statement = connection.prepareStatement("DELETE FROM password_resets WHERE account_id = ?")) {
            statement.setLong(1, id); statement.executeUpdate();
        }
    }

    private static void event(Connection connection, long id, String type) throws SQLException {
        try (var statement = connection.prepareStatement("INSERT INTO owner_account_events (account_id, event_type, actor) VALUES (?, ?, 'DATABASE_OWNER_CLI')")) {
            statement.setLong(1, id); statement.setString(2, type); statement.executeUpdate();
        }
    }

    private static String randomPassword(String role) {
        byte[] bytes = new byte[18]; RANDOM.nextBytes(bytes);
        try { return "Tk-" + role + "-" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) + "!"; }
        finally { Arrays.fill(bytes, (byte) 0); }
    }
}
