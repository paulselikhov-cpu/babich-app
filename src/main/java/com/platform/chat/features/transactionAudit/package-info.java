@ApplicationModule(allowedDependencies = {
        "chat.domain.chatUser",
        "chat.domain.location",
        "chat.domain.wallet",
        "chat.domain.city",
        "chat.engines.economy",
        "chat.engines.transactionLog",
}, type = ApplicationModule.Type.OPEN)
package com.platform.chat.features.transactionAudit;

import org.springframework.modulith.ApplicationModule;
