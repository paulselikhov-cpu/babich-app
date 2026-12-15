package com.platform.chat.features.systemLocation.dto;

import java.util.List;

public record DistrictSystemLocationOverview(
        Long districtId,
        int districtLevel,
        long mapVersion,
        long mayorOfficeBalance,
        List<DistrictSystemLocationStatus> locations
) {
}
