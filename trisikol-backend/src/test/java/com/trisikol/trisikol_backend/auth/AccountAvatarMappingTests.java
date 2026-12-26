package com.trisikol.trisikol_backend.auth;

import java.io.StringWriter;
import java.util.Locale;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AccountAvatarMappingTests {
    @Test void mysqlAvatarColumnMatchesExistingBlobWithoutConnectingToDatabase() {
        var ddl = new StringWriter();
        var config = new Configuration().addAnnotatedClass(AccountAvatar.class);
        config.setProperty("hibernate.dialect", "org.hibernate.dialect.MySQLDialect");
        config.setProperty("hibernate.boot.allow_jdbc_metadata_access", "false");
        config.setProperty("jakarta.persistence.schema-generation.database.action", "none");
        config.setProperty("jakarta.persistence.schema-generation.scripts.action", "create");
        config.getProperties().put("jakarta.persistence.schema-generation.scripts.create-target", ddl);
        try (var factory = config.buildSessionFactory()) {
            String sql = ddl.toString().toLowerCase(Locale.ROOT);
            assertTrue(sql.matches("(?s).*image_data\\s+blob\\b.*"), sql);
            assertFalse(sql.contains("tinyblob"), sql);
            assertFalse(sql.contains("mediumblob"), sql);
            assertFalse(sql.contains("longblob"), sql);
        }
    }
}
