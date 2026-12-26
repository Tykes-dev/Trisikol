package com.trisikol.trisikol_backend.rides;

import com.trisikol.trisikol_backend.auth.*;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service @Transactional
public class RideFeedbackService {
    private final RideRepository rides;
    private final RideFeedbackRepository feedback;
    private final AccountRepository accounts;
    public RideFeedbackService(RideRepository rides, RideFeedbackRepository feedback, AccountRepository accounts) {
        this.rides = rides; this.feedback = feedback; this.accounts = accounts;
    }
    public record Input(BigDecimal stars, Boolean skipped) {}
    public record Pending(Long rideId, Long terminalId, String driverName) {}
    public record View(Long rideId, Integer stars, boolean skipped) {}
    @Transactional(readOnly = true)
    public List<Pending> pending(Account passenger) {
        // Offer only the latest completed trip, not a backlog of historic prompts.
        return rides.findFirstByPassengerIdAndStatusOrderByIdDesc(passenger.getId(), "COMPLETED")
            .filter(r -> r.driverId != null && !feedback.existsById(r.id))
            .map(r -> List.of(new Pending(r.id, r.terminalId,
                accounts.findById(r.driverId).map(Account::getName).orElse("Your driver"))))
            .orElse(List.of());
    }
    public View save(Account passenger, Long rideId, Input input) {
        var ride = rides.lockPassengerRide(rideId, passenger.getId()).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found."));
        if (!"COMPLETED".equals(ride.status) || ride.driverId == null) throw new ResponseStatusException(
            HttpStatus.CONFLICT, "Only completed trips with a driver can be rated.");
        if (input == null || input.skipped() == null ||
            (input.skipped() ? input.stars() != null : input.stars() == null || input.stars().stripTrailingZeros().scale() > 0 ||
                input.stars().compareTo(BigDecimal.ONE) < 0 || input.stars().compareTo(new BigDecimal("5")) > 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose 1–5 stars or skip without a rating.");
        }
        Integer stars = input.stars() == null ? null : input.stars().intValueExact();
        var existing = feedback.findById(rideId);
        if (existing.isPresent()) {
            var saved = existing.get();
            if (!Objects.equals(saved.stars, stars) || saved.skipped != input.skipped()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Feedback was already recorded for this trip.");
            }
            return new View(saved.rideId, saved.stars, saved.skipped);
        }
        var entry = new RideFeedback(); entry.rideId = rideId; entry.stars = stars;
        entry.skipped = input.skipped(); entry.createdAt = Instant.now(); feedback.saveAndFlush(entry);
        return new View(entry.rideId, entry.stars, entry.skipped);
    }
}
