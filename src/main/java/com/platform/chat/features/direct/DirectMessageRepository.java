package com.platform.chat.features.direct;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DirectMessageRepository extends JpaRepository<DirectMessage, Long> {
    @EntityGraph(attributePaths = "replyTo")
    Optional<DirectMessage> findByConversationIdAndAuthorIdAndClientMessageId(long conversation, long author, UUID key);
    Optional<DirectMessage> findByConversationIdAndIdAndDeletedFalse(long conversation, long id);
    List<DirectMessage> findByConversationIdAndIdIn(long conversation, Collection<Long> ids);
    List<DirectMessage> findByConversationIdAndAuthorIdAndClientMessageIdIn(long conversation, long author, Collection<UUID> keys);
    boolean existsByConversationIdAndId(long conversation, long id);

    @EntityGraph(attributePaths = "replyTo")
    List<DirectMessage> findByConversationIdOrderByIdDesc(long conversation, Pageable page);
    @EntityGraph(attributePaths = "replyTo")
    List<DirectMessage> findByConversationIdAndIdLessThanOrderByIdDesc(long conversation, long before, Pageable page);
    @EntityGraph(attributePaths = "replyTo")
    List<DirectMessage> findByConversationIdAndIdGreaterThanOrderByIdAsc(long conversation, long after, Pageable page);

    @Modifying
    @Query("""
            UPDATE DirectMessage m SET m.deleted = true
            WHERE m.conversation.id = :conversation AND m.authorId = :author AND m.id IN :ids AND m.deleted = false
            """)
    int markDeleted(long conversation, long author, Collection<Long> ids);

    String UNREAD = """
            m.deleted = false AND m.authorId <> :viewer AND
              ((c.first.id = :viewer AND m.id > c.firstRead) OR (c.second.id = :viewer AND m.id > c.secondRead))
            """;

    interface Unread {
        long getConversationId();
        long getTotal();
    }

    @Query("""
            SELECT c.id AS conversationId, COUNT(m) AS total
            FROM DirectMessage m JOIN m.conversation c WHERE c.id IN :conversations AND
            """ + UNREAD + " GROUP BY c.id")
    List<Unread> unread(long viewer, Collection<Long> conversations);

    @Query("SELECT COUNT(m) FROM DirectMessage m JOIN m.conversation c WHERE " + UNREAD)
    long totalUnread(long viewer);
}
