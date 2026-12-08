package com.platform.chat.features.districtNews.dto;

import com.platform.chat.domain.chatUser.enums.CivicRole;

import java.time.Instant;

public record DistrictNewsItem(
        Long id,
        Long districtId,
        Long authorCharacterId,
        String authorName,
        CivicRole authorCivicRole,
        String content,
        Instant createdAt
) {
}
