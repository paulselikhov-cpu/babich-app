package com.platform.chat.features.worldTravel;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface VisitCommandRepository extends JpaRepository<VisitCommand, Long> {
    Optional<VisitCommand> findByCharacterIdAndRequestId(Long characterId, UUID requestId);
}
