package com.platform.chat.features.transactionAudit.dto;

import java.util.List;

public record DistrictTransactionsPageResponse(
        List<DistrictTransactionItemResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
