package com.platform.chat.features.worldTravel;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SocialPositions {
    public record Position(Long characterId, Long locationId, Long entranceId, Instant arrivesAt) {}

    private final PositionRepository positions;

    public Map<Long, Position> find(Collection<Long> characterIds) {
        if (characterIds.isEmpty()) return Map.of();
        return positions.socialPositions(characterIds).stream()
                .collect(Collectors.toMap(Position::characterId, position -> position));
    }
}
