package com.platform.chat.domain.location.enums;

import lombok.Getter;

/** Производный уровень локации; пороги совпадают с уровнями персонажа. */
@Getter
public enum LocationLevel {
    LEVEL_1(1, 0),
    LEVEL_2(2, 200),
    LEVEL_3(3, 600),
    LEVEL_4(4, 1500),
    LEVEL_5(5, 3500);

    private final int levelNumber;
    private final long xpThreshold;

    LocationLevel(int levelNumber, long xpThreshold) {
        this.levelNumber = levelNumber;
        this.xpThreshold = xpThreshold;
    }

    public static LocationLevel fromXp(long xp) {
        LocationLevel result = LEVEL_1;
        for (LocationLevel level : values()) {
            if (xp >= level.xpThreshold) {
                result = level;
            }
        }
        return result;
    }

    public long getNextLevelXpThreshold() {
        LocationLevel[] levels = values();
        int nextIndex = ordinal() + 1;
        return nextIndex >= levels.length
                ? xpThreshold
                : levels[nextIndex].xpThreshold;
    }
}
