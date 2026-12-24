package com.platform.chat.features.worldTravel;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

interface PositionRepository extends JpaRepository<CharacterPosition, Long> {
    @Query("""
            SELECT new com.platform.chat.features.worldTravel.SocialPositions$Position(
                    p.characterId, p.locationId, j.arrivesAt)
            FROM CharacterPosition p LEFT JOIN p.journey j WHERE p.characterId IN :ids
            """)
    List<SocialPositions.Position> socialPositions(Collection<Long> ids);

    @Query("SELECT p.characterId FROM CharacterPosition p WHERE p.locationId = :locationId")
    List<Long> findCharacterIdsVisiting(Long locationId);

    @Query("""
            SELECT p.characterId FROM CharacterPosition p WHERE p.locationId = :locationId AND (:roomId IS NULL OR p.roomId = :roomId)
            AND NOT EXISTS (SELECT m.id FROM LocationUser m WHERE m.location.id = :locationId AND m.character.id = p.characterId)
            """)
    List<Long> guests(Long locationId, Long roomId);

    @Modifying
    @Query("""
            UPDATE CharacterPosition p SET p.locationId = null, p.roomId = null, p.version = p.version + 1
            WHERE p.locationId = :locationId AND (:characterId IS NULL OR p.characterId = :characterId)
            """)
    int evacuate(Long locationId, Long characterId);
}
