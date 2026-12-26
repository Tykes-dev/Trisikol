package com.trisikol.trisikol_backend.auth;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Component
public class SmtpAccountEmailDelivery implements AccountEmailDelivery {
    private final ObjectProvider<JavaMailSender> senders;
    private final boolean enabled;
    private final String from;
    public SmtpAccountEmailDelivery(ObjectProvider<JavaMailSender> senders,
            @Value("${trisikol.email.enabled:false}") boolean enabled,
            @Value("${trisikol.email.from:}") String from) {
        this.senders = senders; this.enabled = enabled; this.from = from;
    }
    public boolean available() { return enabled && !from.isBlank() && senders.getIfAvailable() != null; }
    public void send(String recipient, String purpose, String link) {
        if (!available()) throw unavailable();
        var message = new SimpleMailMessage(); message.setFrom(from); message.setTo(recipient);
        boolean verify = "VERIFY".equals(purpose);
        message.setSubject(verify ? "Verify your TrisiKol email" : "Reset your TrisiKol password");
        message.setText((verify ? "Confirm your email address" : "Choose a new password") +
            " using the link below. It expires in 15 minutes and can be used once.\n\n" + link +
            "\n\nIf you did not request this, ignore this email. Never share this link or your password.");
        try { senders.getObject().send(message); }
        catch (org.springframework.mail.MailException error) { throw unavailable(); }
    }
    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email could not be sent. Please try again later.");
    }
}
