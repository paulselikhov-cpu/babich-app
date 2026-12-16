package com.platform.chat.features.mayorEngine.dto;

import java.time.Instant;
import java.util.List;

public record MayorEngineOverview(
        Long cityId,
        String cityName,
        int cityLevel,
        long mapVersion,
        long cityXp,
        Integer nextLevelNumber,
        Long nextLevelXpThreshold,
        Long nextLevelUpgradeCost,
        long mayorOfficeBalance,
        boolean levelUpRequirementsMet,
        boolean canLevelUp,
        int cityXpProgressPercent,
        double mayorActivityPercent,
        Instant mayorActivityUpdatedAt,
        Instant mayorActivityExpiresAt,
        Instant taxCollectionAvailableAt,
        Instant newsPublicationAvailableAt,
        Instant breadDistributionAvailableAt,
        int breadCooldownHours,
        int breadRewardQuantity,
        int breadRewardXp,
        int breadRewardActivityPercent,
        boolean shopOpen,
        int shopTaxPercent,
        int shopTaxCooldownHours,
        List<MayorLevelView> levels
) {
}
