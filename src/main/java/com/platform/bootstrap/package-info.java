@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {
                "auth::entityUser",
                "auth::userRepository",
                "chat.domain.chatUser",
                "chat.domain.district"
        }
)
package com.platform.bootstrap;
