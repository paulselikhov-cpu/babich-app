package com.platform.chat.features.direct;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

interface DirectConversationRepository extends JpaRepository<DirectConversation, Long> {
    Optional<DirectConversation> findByFirstIdAndSecondId(long first, long second);

    @Query("""
            SELECT c FROM DirectConversation c JOIN FETCH c.first a JOIN FETCH c.second b
            WHERE c.id = :id AND (a.id = :viewer OR b.id = :viewer)
            """)
    Optional<DirectConversation> findForParticipant(long id, long viewer);

    @Query("""
            SELECT c FROM DirectConversation c JOIN FETCH c.first a JOIN FETCH c.second b
            WHERE (:before = 0 OR c.id < :before)
              AND ((a.id = :viewer AND (:q = '' OR LOCATE(LOWER(:q), LOWER(b.characterName)) > 0))
                OR (b.id = :viewer AND (:q = '' OR LOCATE(LOWER(:q), LOWER(a.characterName)) > 0)))
            ORDER BY c.id DESC
            """)
    List<DirectConversation> list(long viewer, long before, String q, Pageable page);

    @Modifying
    @Query("UPDATE DirectConversation c SET c.firstRead = :through WHERE c.id = :id AND c.firstRead < :through")
    int advanceFirstRead(long id, long through);

    @Modifying
    @Query("UPDATE DirectConversation c SET c.secondRead = :through WHERE c.id = :id AND c.secondRead < :through")
    int advanceSecondRead(long id, long through);
}
