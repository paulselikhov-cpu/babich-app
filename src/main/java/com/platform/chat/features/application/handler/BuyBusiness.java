package com.platform.chat.features.application.handler;

import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.enums.ApplicationMessageKey;
import com.platform.chat.engines.application.enums.ApplicationType;
import com.platform.chat.engines.application.model.ApplicationDecision;
import com.platform.chat.engines.application.model.ApplicationHandler;
import org.springframework.stereotype.Component;

@Component
public class BuyBusiness implements ApplicationHandler {
    @Override
    public ApplicationType getType() {
        return ApplicationType.BUY_BUSINESS;
    }

    @Override
    public ApplicationDecision resolve(Application application) {
        return ApplicationDecision.approved(ApplicationMessageKey.BUSINESS_PERMITTED);
    }
}
