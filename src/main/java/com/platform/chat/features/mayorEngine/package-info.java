@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.city",
                "chat.domain.location",
                "chat.domain.wallet",
                "chat.engines.application",
                "chat.engines.domainEvent",
                "chat.engines.economy",
                "chat.engines.transactionLog",
                "chat.engines.scheduledCheck",
                "chat.features.cityNews::dto",
                "chat.features.cityNews::service"
        },
        type = ApplicationModule.Type.CLOSED
)
package com.platform.chat.features.mayorEngine;

import org.springframework.modulith.ApplicationModule;
