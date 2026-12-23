@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.city",
                "chat.domain.location",
                "chat.domain.wallet",
                "chat.engines.domainEvent",
                "chat.engines.economy",
                "chat.engines.transactionLog"
        },
        type = ApplicationModule.Type.OPEN
)
package com.platform.chat.features.shop;

import org.springframework.modulith.ApplicationModule;
