package com.platform.chat.features.systemLocation.dto;

import java.time.Instant;

public record CitySystemLocationStatus(
        String code,
        String name,
        boolean isOpen,
        boolean availableToOpen,
        Long openingCost,
        Integer requiredLevel,
        Instant openedAt,
        Long ownerId,
        String ownerName
) {
}
