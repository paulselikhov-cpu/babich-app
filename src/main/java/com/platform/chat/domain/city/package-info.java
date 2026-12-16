@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.location",
        },
        type = ApplicationModule.Type.OPEN
)
package com.platform.chat.domain.city;

import org.springframework.modulith.ApplicationModule;