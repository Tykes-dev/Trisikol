package com.trisikol.trisikol_backend.auth;
import jakarta.persistence.*;
@Entity @Table(name = "account_avatars")
public class AccountAvatar {
    @Id Long accountId;
    // Match V10's BLOB (up to 65,535 bytes), not MySQL's default 255-byte TINYBLOB.
    @Lob @Column(name = "image_data", nullable = false, length = 65535) byte[] imageData;
    protected AccountAvatar() {}
}
