package com.platform.chat.domain.location.enums;

import java.util.List;

public final class LocationLevel {
    public static final int START = 1;
    private static final List<Long> PRICES = List.of(100L, 250L, 500L, 1_000L);

    private LocationLevel() {}

    public static int maxPurchasableLevel() {
        return START + PRICES.size();
    }

    public static Long nextPurchaseCost(int level) {
        if (level < START) throw new IllegalArgumentException("Уровень ниже начального");
        int index = level - START;
        return index < PRICES.size() ? PRICES.get(index) : null;
    }
}
