package com.platform.chat.features.shop.dto;

import java.util.List;

public record MarketRestockQuote(
        long totalCost,
        long shopWalletBalance,
        long balanceAfterPurchase,
        List<WarehouseRestockLine> items
) {}
