@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.city",
                "chat.domain.location",
                "chat.domain.wallet",
                "chat.domain.worldMap",
                "chat.domain.room",
                "chat.engines.economy",
                "chat.engines.transactionLog"
        },
        type = ApplicationModule.Type.CLOSED
)
package com.platform.chat.features.systemLocation;

import org.springframework.modulith.ApplicationModule;
