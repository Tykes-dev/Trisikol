package com.trisikol.trisikol_backend.rides;

import jakarta.persistence.*;
import java.time.Instant;

@Entity @Table(name = "ride_feedback")
public class RideFeedback {
    @Id Long rideId;
    Integer stars;
    @Column(nullable = false) boolean skipped;
    @Column(nullable = false) Instant createdAt;
    protected RideFeedback() {}
}
