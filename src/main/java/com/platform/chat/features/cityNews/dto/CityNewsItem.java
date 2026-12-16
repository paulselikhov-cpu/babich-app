package com.platform.chat.features.cityNews.dto;

import com.platform.chat.domain.chatUser.enums.CivicRole;

import java.time.Instant;

public record CityNewsItem(
        Long id,
        Long cityId,
        Long authorCharacterId,
        String authorName,
        CivicRole authorCivicRole,
        String content,
        Instant createdAt
) {
}
