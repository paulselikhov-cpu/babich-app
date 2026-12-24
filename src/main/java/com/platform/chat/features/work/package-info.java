@ApplicationModule(allowedDependencies = {
        "chat.engines.economy",
        "chat.engines.transactionLog",
        "chat.domain.chatUser",
        "chat.domain.location",
        "chat.domain.city",
        "chat.domain.wallet",
        "chat.domain.worldMap",
}, type = ApplicationModule.Type.OPEN)
package com.platform.chat.features.work;

import org.springframework.modulith.ApplicationModule;
