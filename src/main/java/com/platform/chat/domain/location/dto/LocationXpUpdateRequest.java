package com.platform.chat.domain.location.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record LocationXpUpdateRequest(
        @NotNull @PositiveOrZero Long xpLocation
) {
}
