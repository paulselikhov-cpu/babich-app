package com.platform.chat.domain.location.enums;

import com.platform.chat.domain.chatUser.enums.PersonLevel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LocationLevelTest {

    @Test
    void usesTheSameProgressionThresholdsAsCharacters() {
        for (long xp : new long[]{0, 199, 200, 599, 600, 1499, 1500, 3499, 3500}) {
            assertThat(LocationLevel.fromXp(xp).getLevelNumber())
                    .isEqualTo(PersonLevel.fromXp(xp).getLevelNumber());
        }
    }

    @Test
    void providesNextThresholdAndKeepsMaximumLevelProgressComplete() {
        assertThat(LocationLevel.fromXp(200).getNextLevelXpThreshold()).isEqualTo(600);

        LocationLevel level = LocationLevel.fromXp(3500);

        assertThat(level.getNextLevelXpThreshold()).isEqualTo(3500);
    }
}
