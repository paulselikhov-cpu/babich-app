package com.platform.chat.features.shop.dto;

public record UseInventoryItemResponse(
        Long catalogItemId,
        Long remainingQuantity,
        Integer energyRestored,
        Integer currentEnergy
) {
}
