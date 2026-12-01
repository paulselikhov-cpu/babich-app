package com.platform.chat.features.shop.dto;

import java.util.List;

public record ShopPurchaseResponse(
        Long totalAmount,
        Long coinBalance,
        List<ShopItemResponse> purchasedItems
) {
}
