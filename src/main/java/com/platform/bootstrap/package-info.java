@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {
                "auth::entityUser",
                "auth::userRepository",
                "chat.domain.chatUser",
                "chat.domain.city",
                "chat.domain.location",
                "chat.domain.room",
                "chat.domain.wallet",
                "chat.domain.worldMap",
                "chat.engines.chatRoom"
        }
)
package com.platform.bootstrap;
