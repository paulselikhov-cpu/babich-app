package com.platform.chat.domain.location.dto;

import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;

public record CityLocationAdminResponse(
        Long id,
        String code,
        String name,
        LocationType type,
        Long walletBalance,
        int locationLevel
) {
    public static CityLocationAdminResponse from(Location location) {
        return new CityLocationAdminResponse(
                location.getId(),
                location.getCode(),
                location.getName(),
                location.getType(),
                location.getWallet().getBalance(),
                location.getLocationLevel()
        );
    }
}
