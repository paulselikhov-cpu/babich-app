@ApplicationModule(
        allowedDependencies = {
                "chat.domain.location",
                "chat.domain.city",
                "chat.domain.wallet",
                "auth::userRepository",
        },
        type = ApplicationModule.Type.OPEN
)
package com.platform.chat.domain.chatUser;

import org.springframework.modulith.ApplicationModule;
