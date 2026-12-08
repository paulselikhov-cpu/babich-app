package com.platform.chat.domain.district.service;

import java.time.Duration;
import java.time.Instant;

public final class DistrictMayorActivityPolicy {

    public static final Duration ACTIVITY_WINDOW = Duration.ofHours(24);
    public static final Duration DAILY_ACTION_COOLDOWN = Duration.ofHours(24);
    public static final double MAX_ACTIVITY_PERCENT = 100.0;

    private DistrictMayorActivityPolicy() {
    }

    public static Instant expiresAt(Double activityPercent, Instant updatedAt) {
        if (activityPercent == null || updatedAt == null) {
            return null;
        }

        double clampedPercent = Math.max(0.0, Math.min(MAX_ACTIVITY_PERCENT, activityPercent));
        long remainingMillis = Math.round(ACTIVITY_WINDOW.toMillis() * clampedPercent / MAX_ACTIVITY_PERCENT);
        return updatedAt.plusMillis(remainingMillis);
    }

    public static double remainingPercent(Double activityPercent, Instant updatedAt, Instant now) {
        if (activityPercent == null || updatedAt == null || !updatedAt.isBefore(now)) {
            return activityPercent == null ? 0.0 : Math.max(0.0, Math.min(MAX_ACTIVITY_PERCENT, activityPercent));
        }

        double elapsedPercent = Duration.between(updatedAt, now).toMillis()
                * MAX_ACTIVITY_PERCENT / ACTIVITY_WINDOW.toMillis();
        return Math.max(0.0, Math.min(MAX_ACTIVITY_PERCENT, activityPercent) - elapsedPercent);
    }

    public static Instant nextAvailableAt(Instant lastUsedAt) {
        return lastUsedAt == null ? null : lastUsedAt.plus(DAILY_ACTION_COOLDOWN);
    }

    public static boolean isDailyActionAvailable(Instant lastUsedAt, Instant now) {
        Instant nextAvailableAt = nextAvailableAt(lastUsedAt);
        return nextAvailableAt == null || !nextAvailableAt.isAfter(now);
    }
}
