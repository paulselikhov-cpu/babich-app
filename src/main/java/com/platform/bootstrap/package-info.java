@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {
                "auth::entityUser",
                "auth::userRepository",
                "chat.domain.chatUser",
                "chat.domain.district",
                "chat.domain.location",
                "chat.domain.room",
                "chat.domain.wallet",
                "chat.domain.worldMap",
                "chat.engines.application",
                "chat.engines.chatRoom",
                "chat.features.direct",
                "chat.features.social"
        }
)
package com.platform.bootstrap;
