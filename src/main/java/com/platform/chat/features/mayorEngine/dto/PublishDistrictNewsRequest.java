package com.platform.chat.features.mayorEngine.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PublishDistrictNewsRequest(
        @NotBlank
        @Size(max = 1000)
        String content
) {
}
