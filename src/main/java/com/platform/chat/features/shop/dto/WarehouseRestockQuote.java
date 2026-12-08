package com.platform.chat.features.shop.dto;

import java.util.List;

public record WarehouseRestockQuote(
        boolean warehouseOpen,
        int batchSize,
        int costPercent,
        long totalCost,
        long shopWalletBalance,
        List<WarehouseRestockLine> items
) {
}
