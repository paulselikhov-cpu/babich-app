package com.platform.chat.features.shop.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record ShopPurchaseRequest(
        @NotNull UUID requestId,
        @NotEmpty List<@NotNull @Valid ShopPurchaseLineRequest> items
) {
}
