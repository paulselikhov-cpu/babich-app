package com.platform.chat.features.systemLocation.dto;

import java.time.Instant;

public record DistrictSystemLocationStatus(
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
