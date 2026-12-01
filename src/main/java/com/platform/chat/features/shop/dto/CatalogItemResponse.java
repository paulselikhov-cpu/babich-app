package com.platform.chat.features.shop.dto;

public record CatalogItemResponse(
        Long catalogItemId,
        String code,
        String name,
        String type,
        String foodType,
        Integer energy,
        String image
) {
}
