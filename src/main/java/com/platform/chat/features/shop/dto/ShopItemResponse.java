package com.platform.chat.features.shop.dto;

public record ShopItemResponse(
        Long itemId,
        Long catalogItemId,
        String code,
        String name,
        String type,
        String foodType,
        Integer energy,
        String image,
        Long price,
        Long stock
) {
}
