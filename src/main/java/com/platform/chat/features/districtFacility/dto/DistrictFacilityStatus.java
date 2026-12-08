package com.platform.chat.features.districtFacility.dto;

public record DistrictFacilityStatus(
        String code,
        boolean isActive,
        boolean availableToPurchase,
        long purchaseCost,
        int requiredLevel,
        Long ownerId,
        String ownerName
) {
}
