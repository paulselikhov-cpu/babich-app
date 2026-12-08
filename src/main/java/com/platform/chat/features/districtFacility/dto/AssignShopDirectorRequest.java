package com.platform.chat.features.districtFacility.dto;

import jakarta.validation.constraints.NotNull;

public record AssignShopDirectorRequest(@NotNull Long characterId) {
}
