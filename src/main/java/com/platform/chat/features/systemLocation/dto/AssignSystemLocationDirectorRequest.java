package com.platform.chat.features.systemLocation.dto;

import jakarta.validation.constraints.NotNull;

public record AssignSystemLocationDirectorRequest(@NotNull Long characterId) {
}
