@ApplicationModule(
        allowedDependencies = {
                "auth::JwtService",
                "chat.domain.district",
                "chat.domain.chatUser",
                "chat.domain.location"
        },
        type = ApplicationModule.Type.OPEN
)
package com.platform.chat.engines.webSocket;

import org.springframework.modulith.ApplicationModule;
