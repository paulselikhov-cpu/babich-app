@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.location",
                "chat.domain.city"
        },
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED
)
package com.platform.chat.features.cityNews;

import org.springframework.modulith.ApplicationModule;
