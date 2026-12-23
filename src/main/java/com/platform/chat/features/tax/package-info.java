@org.springframework.modulith.ApplicationModule(allowedDependencies = {
        "chat.domain.chatUser",
        "chat.domain.city",
        "chat.domain.location",
        "chat.domain.wallet",
        "chat.engines.economy",
        "chat.engines.transactionLog"
}, type = org.springframework.modulith.ApplicationModule.Type.OPEN)
package com.platform.chat.features.tax;
