package com.platform.chat.features.shop.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ShopPurchaseLineRequest(
        @NotNull @Positive Long itemId,
        @NotNull @Positive Long quantity
) {
}
