@org.springframework.modulith.ApplicationModule(allowedDependencies = {
        "auth::JwtService",
        "chat.domain.chatUser",
        "chat.domain.district",
        "chat.domain.location",
        "chat.domain.worldMap"
})
package com.platform.chat.features.worldMap;
