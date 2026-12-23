@org.springframework.modulith.ApplicationModule(allowedDependencies = {
        "chat.domain.chatUser",
        "chat.domain.city",
        "chat.domain.location",
        "chat.domain.room",
        "chat.domain.wallet",
        "chat.domain.worldMap",
        "chat.engines.application",
        "chat.engines.application::ApplicationType",
        "chat.engines.economy",
        "chat.engines.domainEvent"
})
package com.platform.chat.features.worldPurchase;
