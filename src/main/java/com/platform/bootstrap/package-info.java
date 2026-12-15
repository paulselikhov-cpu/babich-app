@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {
                "auth::entityUser",
                "auth::userRepository",
                "chat.domain.chatUser",
                "chat.domain.district",
                "chat.domain.location",
                "chat.domain.room",
                "chat.domain.wallet",
                "chat.engines.application",
                "chat.engines.chatRoom"
        }
)
package com.platform.bootstrap;
