package com.platform.chat.engines.chatRoom.repository;

import com.platform.chat.engines.chatRoom.entity.OnlineSession;
import com.platform.chat.engines.chatRoom.repository.projection.LocationOnlineCountProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface OnlineSessionRepository extends JpaRepository<OnlineSession, Long> {

    // у персонажа ровно одна запись или ни одной — Optional, а не List
    Optional<OnlineSession> findByCharacterId(Long characterId);

    List<OnlineSession> findByRoomId(Long roomId);

    String LIVE = " AND EXISTS (SELECT 1 FROM AppPresence a WHERE a.characterId = p.characterId AND a.expiresAt > :now)";

    @Query("SELECT p FROM OnlineSession p WHERE p.location.id = :locationId" + LIVE)
    List<OnlineSession> findLiveByLocationId(Long locationId, Instant now);

    @Query("SELECT COUNT(p) FROM OnlineSession p WHERE p.location.id = :locationId" + LIVE)
    long countByLocationId(Long locationId, Instant now);

    @Query("SELECT p.characterId FROM OnlineSession p WHERE p.location.id = :locationId" + LIVE)
    List<Long> findCharacterIdsByLocationId(Long locationId, Instant now);

    @Query("SELECT p.location.id AS locationId, COUNT(p) AS count " +
            "FROM OnlineSession p WHERE p.location.id IN :locationIds" + LIVE + " GROUP BY p.location.id")
    List<LocationOnlineCountProjection> countByLocationIdIn(@Param("locationIds") List<Long> locationIds, Instant now);
}
