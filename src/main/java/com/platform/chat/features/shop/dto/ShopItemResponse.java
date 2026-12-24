package com.platform.chat.features.shop.dto;

import java.time.Instant;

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
        Long stock,
        boolean unlimitedStock,
        Instant limitResetsAt,
        RestockOffer restock
) {
    public record RestockOffer(long unitCost, int maxQuantity) {}
}
