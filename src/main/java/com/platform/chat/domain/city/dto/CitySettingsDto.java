package com.platform.chat.domain.city.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * DTO настроек города для админской панели (GET/PUT /api/cities/{id}/settings).
 */
public record CitySettingsDto(
        @Min(1) @Max(720)
        int electionDurationHours,
        @Min(1) @Max(365)
        int electionAliveWindowDays,
        @Min(1) @Max(100)
        int electionQuorumPercent,
        @Min(1) @Max(10)
        int electionMaxCandidates,
        @Min(1) @Max(720)
        int recallDurationHours,
        @Min(1) @Max(365)
        int recallAliveWindowDays,
        @Min(1) @Max(100)
        int recallQuorumPercent,
        @Min(0) @Max(1_000_000_000)
        long shopUnlockCost,
        @Min(0) @Max(100)
        int shopTaxPercent,
        @Min(1) @Max(168)
        int shopTaxCooldownHours,
        @Min(0) @Max(1_000_000_000)
        long warehouseUnlockCost,
        @Min(1) @Max(100)
        int warehouseUnlockRequiredLevel,
        @Min(1) @Max(1000)
        int warehouseRestockBatchSize,
        @Min(1) @Max(100)
        int warehouseRestockCostPercent,
        @Min(1) @Max(1000)
        int breadRewardQuantity,
        @Min(0) @Max(1000)
        int breadRewardXp,
        @Min(0) @Max(100)
        int breadRewardActivityPercent,
        @Min(1) @Max(168)
        int breadCooldownHours
) {
}
