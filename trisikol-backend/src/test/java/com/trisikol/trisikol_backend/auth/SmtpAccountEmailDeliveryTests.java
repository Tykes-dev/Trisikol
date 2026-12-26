package com.trisikol.trisikol_backend.auth;

import java.util.Properties;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

/** No SMTP connection, real credentials or database access. */
class SmtpAccountEmailDeliveryTests {
    private static class CapturingSender extends JavaMailSenderImpl {
        final ArrayList<SimpleMailMessage> messages = new ArrayList<>();
        boolean fail;
        @Override public void send(SimpleMailMessage message) {
            if (fail) throw new MailAuthenticationException("synthetic-private-provider-detail");
            messages.add(new SimpleMailMessage(message));
        }
    }
    private SmtpAccountEmailDelivery delivery(JavaMailSender sender, boolean enabled) {
        var beans = new StaticListableBeanFactory();
        beans.addBean("sender", sender);
        return new SmtpAccountEmailDelivery(beans.getBeanProvider(JavaMailSender.class), enabled, "sender@example.test");
    }

    @Test void smtpTransportRequiresAuthenticatedVerifiedStartTlsAndTimeouts() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-email.yml"));
        Properties config = yaml.getObject();
        for (String key : new String[]{"auth", "starttls.enable", "starttls.required", "ssl.checkserveridentity"}) {
            assertEquals("true", config.getProperty("spring.mail.properties[mail.smtp." + key + "]"));
        }
        for (String key : new String[]{"connectiontimeout", "timeout", "writetimeout"}) {
            assertEquals("5000", config.getProperty("spring.mail.properties[mail.smtp." + key + "]"));
        }
    }

    @Test void verificationAndRecoveryUsePlainTextMessages() {
        var sender = new CapturingSender();
        var delivery = delivery(sender, true);
        for (String purpose : new String[]{"VERIFY", "RESET"}) {
            String link = "https://example.test/account/email#token=synthetic";
            delivery.send("recipient@example.test", purpose, link);
        }
        assertEquals(2, sender.messages.size());
        assertEquals("Verify your TrisiKol email", sender.messages.get(0).getSubject());
        assertEquals("Reset your TrisiKol password", sender.messages.get(1).getSubject());
        for (var message : sender.messages) {
            assertEquals("sender@example.test", message.getFrom());
            assertArrayEquals(new String[]{"recipient@example.test"}, message.getTo());
            assertTrue(message.getText().contains("#token=synthetic"));
            assertTrue(message.getText().contains("15 minutes"));
        }
    }

    @Test void disabledDeliveryNeverContactsSender() {
        var sender = new CapturingSender();
        assertThrows(ResponseStatusException.class, () -> delivery(sender, false).send("recipient@example.test", "VERIFY", "synthetic"));
        assertTrue(sender.messages.isEmpty());
    }

    @Test void providerFailureDoesNotExposeProviderDetails() {
        var sender = new CapturingSender();
        sender.fail = true;
        var error = assertThrows(ResponseStatusException.class, () -> delivery(sender, true).send("recipient@example.test", "VERIFY", "synthetic"));
        assertEquals(503, error.getStatusCode().value());
        assertFalse(error.toString().contains("synthetic-private-provider-detail"));
        assertNull(error.getCause());
    }
}
