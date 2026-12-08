package com.platform.chat.features.districtFacility.dto;

public record DistrictExpansionOverview(
        Long districtId,
        int districtLevel,
        long mayorOfficeBalance,
        DistrictFacilityStatus shop,
        DistrictFacilityStatus warehouse
) {
}
