@ApplicationModule(
        allowedDependencies = {
                "auth::JwtService",
                "chat.domain.city",
                "chat.domain.chatUser",
                "chat.domain.location"
        },
        type = ApplicationModule.Type.OPEN
)
package com.platform.chat.engines.webSocket;

import org.springframework.modulith.ApplicationModule;
