package com.trisikol.trisikol_backend.rides;
import java.math.*;
public final class PickupCharge {
    private PickupCharge() {}
    public static BigDecimal calculate(BigDecimal distanceKm, BigDecimal freeKm, BigDecimal stepKm, BigDecimal rate) {
        if (distanceKm == null || distanceKm.signum() < 0 || freeKm.signum() < 0 || stepKm.signum() <= 0 || rate.signum() < 0) {
            throw new IllegalArgumentException("Invalid pickup charge inputs.");
        }
        return distanceKm.subtract(freeKm).max(BigDecimal.ZERO).divide(stepKm, 0, RoundingMode.CEILING)
            .multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }
}
