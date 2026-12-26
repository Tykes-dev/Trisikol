import java.io.InputStream;
import java.nio.file.*;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.*;
import java.sql.*;
import java.util.*;

/** Read-only by default; --start-backend explicitly launches Spring/Flyway after preflight. */
public class AivenConnectionCheck {
    static int port(String value) {
        try { return Integer.parseInt(value); }
        catch (NumberFormatException invalid) { throw new IllegalArgumentException("Use the numeric port shown in Aiven."); }
    }
    record Settings(String host, int port, String database, String username) {
        Settings {
            if (host == null || host.length() > 253 || !host.matches("(?i)[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?")
                    || host.contains("..") || !host.toLowerCase(Locale.ROOT).endsWith(".aivencloud.com")) {
                throw new IllegalArgumentException("Use the Aiven hostname only, without a scheme, port or connection URL.");
            }
            if (port < 1 || port > 65535) throw new IllegalArgumentException("Use the actual Aiven port, between 1 and 65535.");
            if (!"trisikol".equals(database)) throw new IllegalArgumentException("This probe is restricted to the dedicated trisikol database.");
            if (username == null || !username.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}")) {
                throw new IllegalArgumentException("Copy the database username, without a password or URL.");
            }
        }
        String url() { return "jdbc:mysql://" + host + ":" + port + "/" + database; }
    }

    static List<X509Certificate> certificates(Path path) throws Exception {
        try (InputStream input = Files.newInputStream(path)) {
            var parsed = CertificateFactory.getInstance("X.509").generateCertificates(input);
            if (parsed.isEmpty()) throw new IllegalArgumentException("The CA file contains no certificates.");
            var result = new ArrayList<X509Certificate>();
            for (var certificate : parsed) {
                var ca = (X509Certificate) certificate;
                ca.checkValidity();
                if (ca.getBasicConstraints() < 0) throw new IllegalArgumentException("Download the CA certificate, not a server or client certificate.");
                result.add(ca);
            }
            return result;
        }
    }

    static Properties connectionProperties(Settings settings, String password, Path trustStore, String storePassword) {
        var properties = new Properties();
        properties.setProperty("user", settings.username());
        properties.setProperty("password", password);
        properties.setProperty("sslMode", "VERIFY_IDENTITY");
        properties.setProperty("trustCertificateKeyStoreUrl", trustStore.toUri().toASCIIString());
        properties.setProperty("trustCertificateKeyStoreType", "PKCS12");
        properties.setProperty("trustCertificateKeyStorePassword", storePassword);
        properties.setProperty("fallbackToSystemTrustStore", "false");
        properties.setProperty("allowPublicKeyRetrieval", "false");
        properties.setProperty("paranoid", "true");
        properties.setProperty("connectTimeout", "10000");
        properties.setProperty("socketTimeout", "15000");
        properties.setProperty("connectionTimeZone", "UTC");
        properties.setProperty("forceConnectionTimeZoneToSession", "true");
        return properties;
    }

    static Map<String, String> backendEnvironment(Map<String, String> inherited, Settings settings,
            String password, Path trustStore, String storePassword) {
        var environment = new HashMap<>(inherited);
        // Do not inherit an old local/test datasource, external Spring config,
        // Flyway override, or the preflight password into the application.
        environment.keySet().removeIf(key -> {
            String name = key.toUpperCase(Locale.ROOT);
            return name.startsWith("SPRING_") || name.startsWith("SERVER_") || name.startsWith("DB_")
                || name.startsWith("TRISIKOL_AIVEN_");
        });
        environment.put("DB_URL", settings.url());
        environment.put("DB_USERNAME", settings.username());
        environment.put("DB_PASSWORD", password);
        environment.put("TRISIKOL_AIVEN_TRUSTSTORE_URL", trustStore.toUri().toASCIIString());
        environment.put("TRISIKOL_AIVEN_TRUSTSTORE_PASSWORD", storePassword);
        return environment;
    }

    static List<String> backendCommand(Path jar) { return backendCommand(jar, false); }
    static List<String> backendCommand(Path jar, boolean emailEnabled) {
        return List.of(Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(),
            "-jar", jar.toAbsolutePath().toString(),
            "--spring.config.location=classpath:/application.yml,classpath:/application-aiven-desktop.yml" +
                (emailEnabled ? ",classpath:/application-email.yml" : ""),
            "--spring.profiles.active=aiven-desktop", "--server.address=127.0.0.1", "--server.port=8082",
            "--trisikol.recovery.local-outbox=false");
    }

    static void stopBackend(Process backend) {
        if (!backend.isAlive()) return;
        backend.destroy();
        try {
            if (!backend.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) backend.destroyForcibly().waitFor();
        } catch (InterruptedException interrupted) {
            backend.destroyForcibly(); Thread.currentThread().interrupt();
        }
    }

    static void probe(Settings settings, List<X509Certificate> certificates, Path artifactFolder, Path backendJar, String ownerAction) throws Exception {
        String password = System.getenv("TRISIKOL_AIVEN_CHECK_PASSWORD");
        if (password == null || password.isEmpty()) throw new IllegalArgumentException("Enter the database password at the private terminal prompt.");
        byte[] random = new byte[24]; new SecureRandom().nextBytes(random);
        String storePassword = Base64.getEncoder().encodeToString(random);
        char[] storeCharacters = storePassword.toCharArray();
        Path tempFolder = Files.createTempDirectory(artifactFolder, "ca-check-");
        Path trustStore = tempFolder.resolve("ca.p12");
        Properties properties = null;
        try {
            var store = KeyStore.getInstance("PKCS12"); store.load(null, storeCharacters);
            for (int i = 0; i < certificates.size(); i++) store.setCertificateEntry("aiven-ca-" + i, certificates.get(i));
            try (var output = Files.newOutputStream(trustStore)) { store.store(output, storeCharacters); }
            properties = connectionProperties(settings, password, trustStore, storePassword);
            try (Connection connection = DriverManager.getConnection(settings.url(), properties)) {
                // This standalone process never loads the app or runs migrations.
                connection.setReadOnly(true);
                try (var statement = connection.createStatement()) {
                    statement.setQueryTimeout(10);
                    try (var result = statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")) {
                        if (!result.next() || result.getString(2).isBlank()) throw new IllegalStateException("The database session is not encrypted.");
                    }
                    System.out.println("TLS certificate and hostname verification: PASS");
                    try (var result = statement.executeQuery("SELECT DATABASE()")) {
                        if (!result.next() || !settings.database().equals(result.getString(1))) throw new IllegalStateException("Unexpected database selected.");
                    }
                    System.out.println("Read-only MySQL connection: PASS");
                    try (var result = statement.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()")) {
                        result.next(); System.out.println("Tables currently visible in trisikol: " + result.getLong(1));
                        if ((backendJar != null || ownerAction != null) && result.getLong(1) > 0) {
                            try (var historyStatement = connection.createStatement(); var history = historyStatement.executeQuery(
                                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'flyway_schema_history'")) {
                                history.next();
                                if (history.getLong(1) != 1) throw new IllegalStateException(
                                    "The database is nonempty without Flyway history. Stop and review it; do not baseline, clean or delete its tables.");
                            }
                        }
                    }
                    System.out.println("No tables, accounts or trip records were created or changed. Migrations were NOT run.");
                }
            }
            if (ownerAction != null) {
                var inputs = new HashMap<String, String>();
                if ("reset-admin".equals(ownerAction) || "delete-unused-passenger".equals(ownerAction)) {
                    inputs.put("mobile", System.getenv("TRISIKOL_OWNER_MOBILE"));
                    inputs.put("password", System.getenv("TRISIKOL_OWNER_NEW_PASSWORD"));
                }
                System.out.println("Preflight passed. Starting authenticated database-owner operation: " + ownerAction);
                try {
                    Class.forName("com.trisikol.trisikol_backend.auth.OwnerAccountMaintenance")
                        .getMethod("run", String.class, Properties.class, String.class, Map.class)
                        .invoke(null, settings.url(), properties, ownerAction, inputs);
                } catch (java.lang.reflect.InvocationTargetException wrapped) {
                    if (wrapped.getCause() instanceof Exception error) throw error;
                    throw new IllegalStateException("Owner account operation failed. No automatic repair or cleanup was attempted.");
                } finally { inputs.clear(); }
            }
            if (backendJar != null) {
                if (!Files.isRegularFile(backendJar)) throw new IllegalStateException("Backend jar missing. Use start-aiven-backend.ps1 to build it first.");
                try (var socket = new java.net.ServerSocket()) {
                    socket.bind(new java.net.InetSocketAddress("127.0.0.1", 8082));
                } catch (java.net.BindException busy) {
                    throw new IllegalStateException("Port 8082 is already in use. Stop the previous Aiven backend before retrying.");
                }
                System.out.println("Preflight passed. Starting the application; Flyway WILL now apply pending migrations to Aiven trisikol.");
                System.out.println("Desktop API: http://127.0.0.1:8082. Keep this terminal open; Ctrl+C stops it.");
                var builder = new ProcessBuilder(backendCommand(backendJar, Boolean.parseBoolean(System.getenv("TRISIKOL_EMAIL_ENABLED")))).inheritIO();
                var environment = backendEnvironment(System.getenv(), settings, password, trustStore, storePassword);
                builder.environment().clear(); builder.environment().putAll(environment);
                environment.clear();
                Process backend = builder.start();
                builder.environment().clear();
                var shutdown = new Thread(() -> {
                    stopBackend(backend);
                    try { Files.deleteIfExists(trustStore); Files.deleteIfExists(tempFolder); }
                    catch (java.io.IOException ignored) { /* Abrupt termination may leave only the public CA store. */ }
                }, "aiven-backend-shutdown");
                Runtime.getRuntime().addShutdownHook(shutdown);
                try {
                    if (backend.waitFor() != 0) throw new IllegalStateException(
                        "The backend exited with an error. Review the application error locally. No automatic clean, repair or reset was attempted.");
                } finally {
                    stopBackend(backend);
                    try { Runtime.getRuntime().removeShutdownHook(shutdown); }
                    catch (IllegalStateException shuttingDown) { /* The hook is already stopping the child. */ }
                }
            }
        } finally {
            if (properties != null) properties.clear();
            Arrays.fill(storeCharacters, '\0'); Arrays.fill(random, (byte) 0);
            Files.deleteIfExists(trustStore); Files.deleteIfExists(tempFolder);
        }
    }

    static String failure(Exception error) {
        if (error instanceof IllegalArgumentException || error instanceof IllegalStateException) return error.getMessage();
        if (error instanceof CertificateException) return "CA certificate is unreadable, expired or not yet valid. Re-download it from your Aiven service.";
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof java.net.UnknownHostException) return "The Aiven hostname could not be resolved. Check that the service is Running (not powered off/rebuilding) and the host is current.";
            if (cause instanceof java.net.ConnectException) return "The database port could not be reached. Check service status, the current port and network access.";
            if (cause instanceof java.net.SocketTimeoutException) return "The database connection/query timed out. Check service readiness and network access, then retry.";
            if (cause instanceof javax.net.ssl.SSLException) return "TLS verification failed. Check the CA and hostname; do not disable certificate verification.";
        }
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                if ("28000".equals(sql.getSQLState())) return "Authentication was rejected. Check the database username and password privately.";
                if (sql.getErrorCode() == 1049) return "The trisikol database was not found. Create it in Aiven before retrying.";
                String state = sql.getSQLState();
                if (state == null || !state.matches("[A-Z0-9]{5}")) state = "unknown";
                return "MySQL connection/query failed (SQLState " + state + ", error " + sql.getErrorCode() + "). Check service readiness, network access and database permissions.";
            }
        }
        if (error.getClass().getName().startsWith("org.flywaydb.")) return "Migration validation/application failed. Stop and review schema history; do not clean, repair or baseline automatically.";
        if (error instanceof ClassNotFoundException) return "MySQL driver not found. Run this through test-aiven-connection.ps1.";
        return "Local setup failed. Check Java 17+, the CA file and write access to the ignored artifacts folder. No connection details were printed.";
    }

    static void selfTest() {
        int checks = 0;
        var settings = new Settings("mysql-demo.aivencloud.com", 12345, "trisikol", "avnadmin");
        if (!settings.url().equals("jdbc:mysql://mysql-demo.aivencloud.com:12345/trisikol")) throw new AssertionError(); checks++;
        for (String host : List.of("https://mysql-demo.aivencloud.com", "mysql-demo.aivencloud.com:12345", "user@mysql-demo.aivencloud.com", "mysql-demo.aivencloud.com?sslMode=DISABLED", "localhost", "a..aivencloud.com")) {
            try { new Settings(host, 12345, "trisikol", "avnadmin"); throw new AssertionError("Unsafe host accepted"); }
            catch (IllegalArgumentException expected) { checks++; }
        }
        for (int port : new int[]{0, 65536}) {
            try { new Settings(settings.host(), port, "trisikol", "avnadmin"); throw new AssertionError("Invalid port accepted"); }
            catch (IllegalArgumentException expected) { checks++; }
        }
        try { new Settings(settings.host(), 12345, "defaultdb", "avnadmin"); throw new AssertionError("Wrong database accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        try { new Settings(settings.host(), 12345, "trisikol", "user:password"); throw new AssertionError("Unsafe username accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        var properties = connectionProperties(settings, "synthetic-only", Path.of("ca-test.p12"), "synthetic-store-only");
        for (var entry : Map.of("sslMode", "VERIFY_IDENTITY", "fallbackToSystemTrustStore", "false", "allowPublicKeyRetrieval", "false", "paranoid", "true", "connectTimeout", "10000", "socketTimeout", "15000").entrySet()) {
            if (!entry.getValue().equals(properties.getProperty(entry.getKey()))) throw new AssertionError(entry.getKey()); checks++;
        }
        String message = failure(new SQLException("SECRET_SHOULD_NOT_APPEAR", "28000"));
        if (!message.contains("Authentication") || message.contains("SECRET")) throw new AssertionError(); checks++;
        if (!failure(new SQLException("SECRET_SHOULD_NOT_APPEAR", "42000", 1049)).contains("not found")) throw new AssertionError(); checks++;
        if (!failure(new SQLException("SECRET_SHOULD_NOT_APPEAR", "08001", new javax.net.ssl.SSLHandshakeException("SECRET"))).startsWith("TLS verification failed")) throw new AssertionError(); checks++;
        try { port("SECRET_SHOULD_NOT_APPEAR"); throw new AssertionError("Invalid port accepted"); }
        catch (IllegalArgumentException expected) { if (failure(expected).contains("SECRET")) throw new AssertionError(); checks++; }
        var environment = backendEnvironment(Map.of("SPRING_PROFILES_ACTIVE", "local", "SPRING_APPLICATION_JSON", "old-config",
            "DB_URL", "jdbc:h2:file:old", "TRISIKOL_AIVEN_CHECK_PASSWORD", "probe-only", "PATH", "keep-path",
            "TRISIKOL_ADMIN_PASSWORD", "synthetic-admin"), settings, "synthetic-db", Path.of("ca-test.p12"), "synthetic-store");
        for (String key : List.of("SPRING_PROFILES_ACTIVE", "SPRING_APPLICATION_JSON", "TRISIKOL_AIVEN_CHECK_PASSWORD")) {
            if (environment.containsKey(key)) throw new AssertionError("Old environment retained"); checks++;
        }
        if (!settings.url().equals(environment.get("DB_URL")) || !settings.username().equals(environment.get("DB_USERNAME"))
                || !"synthetic-db".equals(environment.get("DB_PASSWORD"))) throw new AssertionError(); checks++;
        if (!"keep-path".equals(environment.get("PATH")) || !"synthetic-admin".equals(environment.get("TRISIKOL_ADMIN_PASSWORD"))) throw new AssertionError(); checks++;
        if (!"synthetic-store".equals(environment.get("TRISIKOL_AIVEN_TRUSTSTORE_PASSWORD"))) throw new AssertionError(); checks++;
        var command = backendCommand(Path.of("app.jar"));
        if (!command.contains("--spring.profiles.active=aiven-desktop") || !command.contains("--server.address=127.0.0.1")
                || !command.contains("--server.port=8082") || command.toString().contains("synthetic-")) throw new AssertionError(); checks++;
        if (command.toString().contains("application-email.yml")) throw new AssertionError("Email must be opt-in"); checks++;
        var emailCommand = backendCommand(Path.of("app.jar"), true);
        if (!emailCommand.contains("--spring.config.location=classpath:/application.yml,classpath:/application-aiven-desktop.yml,classpath:/application-email.yml") ||
            !emailCommand.contains("--spring.profiles.active=aiven-desktop") || emailCommand.toString().contains("SMTP_PASSWORD"))
            throw new AssertionError("Email config must retain the verified database profile without credential arguments"); checks++;
        if (!failure(new SQLException("SECRET", "08001", new java.net.UnknownHostException("SECRET"))).contains("hostname could not be resolved")) throw new AssertionError(); checks++;
        if (!failure(new SQLException("SECRET", "08001", new java.net.ConnectException("SECRET"))).contains("port could not be reached")) throw new AssertionError(); checks++;
        if (!failure(new SQLException("SECRET", "08001", new java.net.SocketTimeoutException("SECRET"))).contains("timed out")) throw new AssertionError(); checks++;
        String nestedSql = failure(new RuntimeException("SECRET", new SQLException("SECRET", "23000", 1062)));
        if (!nestedSql.contains("23000") || !nestedSql.contains("1062") || nestedSql.contains("SECRET")) throw new AssertionError(); checks++;
        if (failure(new SQLException("SECRET", "SECRET_STATE", 1)).contains("SECRET")) throw new AssertionError(); checks++;
        System.out.println(checks + " local safety checks passed. No cloud connection attempted.");
    }

    public static void main(String[] args) {
        try {
            if (Arrays.asList(args).contains("--self-test")) { selfTest(); return; }
            var settings = new Settings(System.getenv("TRISIKOL_AIVEN_CHECK_HOST"), port(System.getenv("TRISIKOL_AIVEN_CHECK_PORT")),
                    System.getenv("TRISIKOL_AIVEN_CHECK_DATABASE"), System.getenv("TRISIKOL_AIVEN_CHECK_USERNAME"));
            var certificates = certificates(Path.of(System.getenv("TRISIKOL_AIVEN_CHECK_CA")));
            Class.forName("com.mysql.cj.jdbc.Driver");
            if (Arrays.asList(args).contains("--check-setup")) {
                System.out.println("Configuration, CA validity and MySQL driver: PASS");
                System.out.println("No password requested, no network connection attempted, and no migrations run.");
                return;
            }
            Path backendJar = Arrays.asList(args).contains("--start-backend")
                ? Path.of(System.getenv("TRISIKOL_AIVEN_CHECK_BACKEND_JAR")) : null;
            String ownerAction = Arrays.asList(args).contains("--owner-operation") ? System.getenv("TRISIKOL_OWNER_ACTION") : null;
            if (Arrays.asList(args).contains("--owner-operation") && !Set.of("list-admins", "reset-admin", "setup-test-users", "reset-test-passwords", "delete-unused-passenger").contains(ownerAction == null ? "" : ownerAction)) {
                throw new IllegalArgumentException("Choose a supported owner account operation.");
            }
            if (backendJar != null && ownerAction != null) throw new IllegalArgumentException("Run owner maintenance separately from backend startup.");
            probe(settings, certificates, Path.of(System.getenv("TRISIKOL_AIVEN_CHECK_ARTIFACTS")), backendJar, ownerAction);
        } catch (Exception error) {
            System.err.println("Connection check stopped: " + failure(error));
            System.exit(1);
        }
    }
}
