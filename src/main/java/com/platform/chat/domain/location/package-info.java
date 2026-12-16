@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.room",
                "chat.domain.city",
                "chat.domain.wallet",
                "chat.domain.worldMap",
        },
        type = ApplicationModule.Type.OPEN
)
package com.platform.chat.domain.location;

import org.springframework.modulith.ApplicationModule;
