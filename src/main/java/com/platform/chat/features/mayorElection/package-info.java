@ApplicationModule(
        allowedDependencies = {
                "chat.engines.poll",
                "chat.engines.scheduledCheck",
                "chat.engines.domainEvent",
                "chat.domain.chatUser",
                "chat.domain.city",
                "chat.domain.location",
        },
        type = ApplicationModule.Type.OPEN
)
package com.platform.chat.features.mayorElection;

import org.springframework.modulith.ApplicationModule;
