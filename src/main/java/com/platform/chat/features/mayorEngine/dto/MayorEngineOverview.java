package com.platform.chat.features.mayorEngine.dto;

import com.platform.chat.domain.city.service.MayorActivity;
import java.time.Instant;

public record MayorEngineOverview(
        Long cityId,
        String cityName,
        int cityLevel,
        int maxLevel,
        long mapVersion,
        Integer nextLevelNumber,
        String nextLevelEffect,
        Long nextLevelUpgradeCost,
        long mayorOfficeBalance,
        boolean canLevelUp,
        MayorActivity.Snapshot activity,
        Instant newsPublicationAvailableAt,
        Instant breadDistributionAvailableAt,
        int breadCooldownHours,
        int breadRewardQuantity
) {
}
