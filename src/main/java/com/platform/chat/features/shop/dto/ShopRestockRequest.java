package com.platform.chat.features.shop.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.UUID;

public record ShopRestockRequest(
        @NotNull UUID requestId,
        @NotNull @Positive Long itemId,
        @Positive int quantity,
        @PositiveOrZero long expectedCost
) {
}
