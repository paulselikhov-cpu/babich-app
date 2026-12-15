package com.platform.chat.engines.chatRoom.repository;

import com.platform.chat.engines.chatRoom.entity.OnlineSession;
import com.platform.chat.engines.chatRoom.repository.projection.LocationOnlineCountProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OnlineSessionRepository extends JpaRepository<OnlineSession, Long> {

    // у персонажа ровно одна запись или ни одной — Optional, а не List
    Optional<OnlineSession> findByCharacterId(Long characterId);

    List<OnlineSession> findByRoomId(Long roomId);

    List<OnlineSession> findByLocationId(Long locationId);

    long countByLocationId(Long locationId); // для счётчика на кнопке 👥

    @Query("SELECT p.character.id FROM OnlineSession p WHERE p.location.id = :locationId")
    List<Long> findCharacterIdsByLocationId(@Param("locationId") Long locationId);

    @Query("SELECT p.location.id AS locationId, COUNT(p) AS count " +
            "FROM OnlineSession p WHERE p.location.id IN :locationIds " +
            "GROUP BY p.location.id")
    List<LocationOnlineCountProjection> countByLocationIdIn(@Param("locationIds") List<Long> locationIds);
}
