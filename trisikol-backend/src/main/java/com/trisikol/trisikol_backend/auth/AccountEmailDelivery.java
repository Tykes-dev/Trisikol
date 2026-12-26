package com.trisikol.trisikol_backend.auth;

public interface AccountEmailDelivery {
    boolean available();
    void send(String recipient, String purpose, String link);
}
