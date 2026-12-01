package com.platform.chat.features.shop.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record ShopRestockRequest(
        @NotNull @Positive Long catalogItemId,
        @NotNull @Positive Long quantity,
        @NotNull @PositiveOrZero Long unitPrice
) {
}
