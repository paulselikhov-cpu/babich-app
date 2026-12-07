package com.platform.chat.domain.location.dto;

import java.time.LocalDateTime;

/** Сырая проекция из БД — presenceId null означает offline. */
public record LocationUserProjection(
        Long characterId,
        String characterName,
        LocalDateTime lastSeenAt,
        Long presenceId,
        Long roomId,
        String roomName
) {
    public boolean isOnline() {
        return presenceId != null;
    }
}