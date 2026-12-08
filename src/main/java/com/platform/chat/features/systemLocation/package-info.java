@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.district",
                "chat.domain.location",
                "chat.domain.wallet"
        },
        type = ApplicationModule.Type.CLOSED
)
package com.platform.chat.features.systemLocation;

import org.springframework.modulith.ApplicationModule;
