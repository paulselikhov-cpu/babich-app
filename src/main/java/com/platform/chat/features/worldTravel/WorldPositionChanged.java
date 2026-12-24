package com.platform.chat.features.worldTravel;

public record WorldPositionChanged(Long characterId, Long privateLocationId) {
    public WorldPositionChanged(Long characterId) {
        this(characterId, null);
    }
}
