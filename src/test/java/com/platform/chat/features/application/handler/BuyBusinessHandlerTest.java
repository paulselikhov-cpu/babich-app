package com.platform.chat.features.application.handler;

import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.enums.ApplicationMessageKey;
import com.platform.chat.engines.application.enums.ApplicationStatus;
import com.platform.chat.engines.application.enums.ApplicationType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BuyBusinessHandlerTest {
    @Test
    void approvesWithoutChangingTheCharacterOrChargingTheWallet() {
        var handler = new BuyBusiness();
        var application = new Application();
        var decision = handler.resolve(application);

        assertThat(handler.getType()).isEqualTo(ApplicationType.BUY_BUSINESS);
        assertThat(decision.status()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(decision.messageKey()).isEqualTo(ApplicationMessageKey.BUSINESS_PERMITTED);
        assertThat(decision.events()).isEmpty();
        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.PENDING);
    }
}
