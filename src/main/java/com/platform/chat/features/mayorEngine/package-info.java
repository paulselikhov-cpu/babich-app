@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.district",
                "chat.domain.location",
                "chat.domain.wallet",
                "chat.engines.application",
                "chat.engines.domainEvent",
                "chat.engines.scheduledCheck",
                "chat.features.districtNews::dto",
                "chat.features.districtNews::service"
        },
        type = ApplicationModule.Type.CLOSED
)
package com.platform.chat.features.mayorEngine;

import org.springframework.modulith.ApplicationModule;
