package com.platform.chat.features.shop.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record ShopPurchaseRequest(
        @NotEmpty List<@Valid ShopPurchaseLineRequest> items
) {
}
