package com.platform.chat.features.shop.dto;

public record WarehouseRestockLine(
        Long catalogItemId,
        String itemName,
        long quantity,
        long unitCost,
        long totalCost
) {
}
