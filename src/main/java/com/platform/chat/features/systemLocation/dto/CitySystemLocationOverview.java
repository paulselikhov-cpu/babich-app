package com.platform.chat.features.systemLocation.dto;

import java.util.List;

public record CitySystemLocationOverview(
        Long cityId,
        int cityLevel,
        long mapVersion,
        long mayorOfficeBalance,
        List<CitySystemLocationStatus> locations
) {
}
