package com.platform.chat.features.transactionAudit.dto;

import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;

import java.time.LocalDateTime;

public record DistrictTransactionItemResponse(
        Long id,
        LocalDateTime createdAt,
        Long characterId,
        String characterName,
        String username,
        String resourceType,
        Long amount,
        CoinUpdateReason reason,
        Long relatedEntityId
) {
}
