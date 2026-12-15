package com.platform.chat.engines.chatRoom.repository;

import com.platform.chat.engines.chatRoom.entity.AppPresence;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AppPresenceRepository extends JpaRepository<AppPresence, String> {
    @Modifying
    @Query(value = """
            INSERT INTO app_presence (session_id, sequence, expires_at, closed)
            VALUES (:sessionId, 0, :now, false)
            ON CONFLICT (session_id) DO NOTHING
            """, nativeQuery = true)
    void initializeSession(String sessionId, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM AppPresence p WHERE p.sessionId = :sessionId")
    Optional<AppPresence> lockSession(String sessionId);

    @Query("SELECT p.sessionId FROM AppPresence p WHERE p.expiresAt < :cutoff ORDER BY p.sessionId")
    List<String> findExpiredSessionIds(Instant cutoff);
    boolean existsByCharacterIdAndExpiresAtAfter(Long characterId, Instant cutoff);
}
