package com.platform.chat.features.worldTravel;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface PositionRepository extends JpaRepository<CharacterPosition, Long> {
    @Modifying
    @Query("""
            UPDATE CharacterPosition p SET p.locationId = null, p.roomId = null, p.version = p.version + 1
            WHERE p.locationId = :locationId AND (:characterId IS NULL OR p.characterId = :characterId)
            """)
    int evacuate(Long locationId, Long characterId);
}
