@ApplicationModule(allowedDependencies = {
        "chat.domain.chatUser",
        "chat.engines.transactionLog",
}, type = ApplicationModule.Type.OPEN)
package com.platform.chat.features.transactionAudit;

import org.springframework.modulith.ApplicationModule;
