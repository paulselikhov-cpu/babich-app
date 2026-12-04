package com.platform.chat.domain.location.dto;

import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationLevel;
import com.platform.chat.domain.location.enums.LocationType;

public record DistrictLocationAdminResponse(
        Long id,
        String code,
        String name,
        LocationType type,
        Long xpLocation,
        Long walletBalance,
        int locationLevel,
        long xpThreshold
) {
    public static DistrictLocationAdminResponse from(Location location) {
        long xp = location.getXpLocation() == null ? 0L : location.getXpLocation();
        LocationLevel level = LocationLevel.fromXp(xp);
        return new DistrictLocationAdminResponse(
                location.getId(),
                location.getCode(),
                location.getName(),
                location.getType(),
                xp,
                location.getWallet().getBalance(),
                level.getLevelNumber(),
                level.getNextLevelXpThreshold()
        );
    }
}
