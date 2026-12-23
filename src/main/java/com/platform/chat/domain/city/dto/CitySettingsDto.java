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
        @Min(1) @Max(1000)
        int breadRewardQuantity,
        @Min(1) @Max(168)
        int breadCooldownHours
) {
}
