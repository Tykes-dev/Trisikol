package com.trisikol.trisikol_backend.rides;

import java.time.Duration;
import java.time.Instant;

/** A source-independent location reading. Authenticating its source is the caller's responsibility. */
record LocationFix(Double latitude, Double longitude, Double accuracyMetres, Instant capturedAt) {
    boolean isUsable(Instant now, Duration maxAge, Duration futureTolerance, double maxAccuracyMetres) {
        return latitude != null && longitude != null && accuracyMetres != null && capturedAt != null
                && Double.isFinite(latitude) && Math.abs(latitude) <= 90
                && Double.isFinite(longitude) && Math.abs(longitude) <= 180
                && Double.isFinite(accuracyMetres) && accuracyMetres >= 0 && accuracyMetres <= maxAccuracyMetres
                && !capturedAt.isBefore(now.minus(maxAge)) && !capturedAt.isAfter(now.plus(futureTolerance));
    }

    double distanceToMetres(double targetLatitude, double targetLongitude) {
        double originLat = Math.toRadians(latitude);
        double targetLat = Math.toRadians(targetLatitude);
        double deltaLon = Math.toRadians(longitude - targetLongitude);
        double haversine = Math.pow(Math.sin((originLat - targetLat) / 2), 2)
                + Math.cos(originLat) * Math.cos(targetLat) * Math.pow(Math.sin(deltaLon / 2), 2);
        double bounded = Math.max(0, Math.min(1, haversine));
        return 6371000 * 2 * Math.atan2(Math.sqrt(bounded), Math.sqrt(1 - bounded));
    }
}
