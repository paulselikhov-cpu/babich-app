package com.platform.chat.features.worldTravel;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface JourneyRepository extends JpaRepository<Journey, Long> {
    Optional<Journey> findByCharacterIdAndRequestId(Long characterId, UUID requestId);
}
