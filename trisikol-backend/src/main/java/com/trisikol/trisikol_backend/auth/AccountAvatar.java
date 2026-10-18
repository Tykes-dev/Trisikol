package com.trisikol.trisikol_backend.auth;
import jakarta.persistence.*;
@Entity @Table(name = "account_avatars")
public class AccountAvatar {
    @Id Long accountId;
    @Lob @Column(nullable = false) byte[] imageData;
    protected AccountAvatar() {}
}
