package com.platform.chat.features.shop.dto;

public record UserInventoryItemResponse(
        Long catalogItemId,
        String code,
        String name,
        String type,
        String foodType,
        Integer energy,
        String image,
        Long quantity
) {
}
