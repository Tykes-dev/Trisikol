package com.trisikol.trisikol_backend;

import com.zaxxer.hikari.HikariConfig;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.*;
import org.springframework.core.io.ClassPathResource;
import static org.junit.jupiter.api.Assertions.*;

/** Configuration binding only: these tests do not contact Aiven or change a database. */
class AivenDesktopProfileTests {
    private Properties profile() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-aiven-desktop.yml"));
        return yaml.getObject();
    }

    @Test void hikariReceivesExactConnectorPropertyNamesAndVerifiedTls() {
        var environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new PropertiesPropertySource("aiven-profile", profile()));
        environment.getPropertySources().addFirst(new MapPropertySource("test-only", Map.of(
            "TRISIKOL_AIVEN_TRUSTSTORE_URL", "file:///synthetic-ca.p12",
            "TRISIKOL_AIVEN_TRUSTSTORE_PASSWORD", "synthetic-store")));
        HikariConfig hikari = Binder.get(environment).bind("spring.datasource.hikari", Bindable.of(HikariConfig.class)).get();
        var properties = hikari.getDataSourceProperties();
        assertEquals("VERIFY_IDENTITY", properties.get("sslMode").toString());
        assertEquals("file:///synthetic-ca.p12", properties.get("trustCertificateKeyStoreUrl").toString());
        assertEquals("synthetic-store", properties.get("trustCertificateKeyStorePassword").toString());
        assertEquals("PKCS12", properties.get("trustCertificateKeyStoreType").toString());
        for (String name : new String[]{"allowPublicKeyRetrieval", "fallbackToSystemTrustStore"}) {
            assertEquals("false", properties.get(name).toString());
        }
        assertEquals("true", properties.get("paranoid").toString());
        assertEquals("UTC", properties.get("connectionTimeZone").toString());
        assertEquals(3, hikari.getMaximumPoolSize());
        assertEquals(1, hikari.getMinimumIdle());
    }

    @Test void desktopModeIsLoopbackOnlyAndCannotCleanOrBaselineTheCloudDatabase() {
        var properties = profile();
        assertEquals("127.0.0.1", properties.getProperty("server.address"));
        assertEquals("8082", properties.getProperty("server.port"));
        assertEquals("true", properties.getProperty("spring.flyway.clean-disabled"));
        assertEquals("false", properties.getProperty("spring.flyway.baseline-on-migrate"));
        assertEquals("false", properties.getProperty("trisikol.recovery.local-outbox"));
        assertEquals("false", properties.getProperty("server.servlet.session.cookie.secure"));
        assertEquals("com.mysql.cj.jdbc.Driver", properties.getProperty("spring.datasource.driver-class-name"));
        assertFalse(properties.toString().contains("jdbc:h2"));
    }
}
