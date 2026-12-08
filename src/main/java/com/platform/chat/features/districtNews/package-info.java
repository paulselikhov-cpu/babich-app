@ApplicationModule(
        allowedDependencies = {
                "chat.domain.chatUser",
                "chat.domain.district"
        },
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED
)
package com.platform.chat.features.districtNews;

import org.springframework.modulith.ApplicationModule;
