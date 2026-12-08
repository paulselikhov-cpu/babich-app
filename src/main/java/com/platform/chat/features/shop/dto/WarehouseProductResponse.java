package com.platform.chat.features.shop.dto;

public record WarehouseProductResponse(
        Long catalogItemId,
        String code,
        String name,
        String type,
        String image,
        long unitCost,
        boolean unlimitedStock
) {
}
