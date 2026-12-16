package com.platform.chat.features.social;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Collection;
import java.util.Set;

interface SocialRepository extends JpaRepository<Friendship, Long> {
    interface PersonRow {
        Long getId();
        String getCharacterName();
        String getAvatarUrl();
        String getSortName();
        boolean getRelated();
    }

    Optional<Friendship> findByFirstIdAndSecondId(long first, long second);

    @Query("""
            SELECT c FROM Friendship f
            JOIN ChatUser c ON c.id = CASE WHEN f.first.id = :viewer THEN f.second.id ELSE f.first.id END
            WHERE f.accepted AND (f.first.id = :viewer OR f.second.id = :viewer)
            """)
    List<ChatUser> acceptedContacts(long viewer);

    @Query("""
            SELECT CASE WHEN f.first.id = :viewer THEN f.second.id ELSE f.first.id END
            FROM Friendship f WHERE f.accepted AND
              ((f.first.id = :viewer AND f.second.id IN :contacts)
                OR (f.second.id = :viewer AND f.first.id IN :contacts))
            """)
    Set<Long> acceptedAmong(long viewer, Collection<Long> contacts);

    @Query("""
            SELECT c.id AS id, c.characterName AS characterName, c.avatarUrl AS avatarUrl,
                   LOWER(c.characterName) AS sortName, (f.initiatorId = :viewer) AS related
            FROM Friendship f
            JOIN ChatUser c ON c.id = CASE WHEN f.first.id = :viewer THEN f.second.id ELSE f.first.id END
            WHERE f.accepted = :accepted AND (f.first.id = :viewer OR f.second.id = :viewer)
              AND (:q = '' OR LOCATE(LOWER(:q), LOWER(c.characterName)) > 0)
              AND (LOWER(c.characterName) > :name OR (LOWER(c.characterName) = :name AND c.id > :id))
            ORDER BY LOWER(c.characterName), c.id
            """)
    List<PersonRow> contacts(long viewer, boolean accepted, String q, String name, long id, Pageable page);

    @Query("""
            SELECT c.id AS id, c.characterName AS characterName, c.avatarUrl AS avatarUrl,
                   LOWER(c.characterName) AS sortName, (f.id IS NOT NULL) AS related
            FROM OnlineSession p JOIN p.character c
            LEFT JOIN Friendship f ON f.accepted AND
              ((f.first.id = :viewer AND f.second.id = c.id) OR (f.second.id = :viewer AND f.first.id = c.id))
            WHERE p.location.id = :location
              AND (:friendsOnly = false OR f.id IS NOT NULL)
              AND EXISTS (SELECT 1 FROM AppPresence a WHERE a.characterId = c.id AND a.expiresAt > :now)
              AND (:q = '' OR LOCATE(LOWER(:q), LOWER(c.characterName)) > 0)
              AND (LOWER(c.characterName) > :name OR (LOWER(c.characterName) = :name AND c.id > :id))
            ORDER BY LOWER(c.characterName), c.id
            """)
    List<PersonRow> visitors(long location, long viewer, Instant now, boolean friendsOnly, String q, String name, long id, Pageable page);

    long countByFirstIdAndAcceptedFalseAndInitiatorIdNot(Long firstId, Long initiatorId);
    long countBySecondIdAndAcceptedFalseAndInitiatorIdNot(Long secondId, Long initiatorId);
}
