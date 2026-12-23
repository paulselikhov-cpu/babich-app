package com.platform.chat.domain.location.enums;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class LocationLevelTest {
    @Test
    void usesTheStoredLevelToQuoteTheNextPurchase() {
        assertThat(LocationLevel.nextPurchaseCost(LocationLevel.START)).isEqualTo(100);
        assertThat(LocationLevel.nextPurchaseCost(2)).isEqualTo(250);
        assertThat(LocationLevel.nextPurchaseCost(5)).isNull();
        assertThatIllegalArgumentException().isThrownBy(() -> LocationLevel.nextPurchaseCost(0));
    }
}
