package com.platform.chat.features.direct;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "direct_messages",
        uniqueConstraints = @UniqueConstraint(columnNames = {"conversation_id", "author_id", "client_message_id"}),
        indexes = @Index(columnList = "conversation_id,id"))
class DirectMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private DirectConversation conversation;

    @Column(name = "author_id", nullable = false)
    private long authorId;

    @Column(name = "client_message_id", nullable = false)
    private UUID clientMessageId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(nullable = false)
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reply_to_id")
    private DirectMessage replyTo;

    @Column(nullable = false)
    private boolean deleted;

    private Long forwardedMessageId;
    private String forwardedFrom;

    DirectMessage(DirectConversation conversation, long authorId, UUID clientMessageId, String content) {
        this(conversation, authorId, clientMessageId, content, null);
    }

    DirectMessage(DirectConversation conversation, long authorId, UUID clientMessageId, String content, DirectMessage replyTo) {
        this.conversation = conversation;
        this.authorId = authorId;
        this.clientMessageId = clientMessageId;
        this.content = content;
        this.createdAt = Instant.now();
        this.replyTo = replyTo;
    }

    static DirectMessage forward(DirectConversation destination, long authorId, UUID key,
                                 DirectMessage original, String originalAuthor) {
        var copy = new DirectMessage(destination, authorId, key, original.getContent());
        copy.forwardedMessageId = original.getId();
        copy.forwardedFrom = originalAuthor;
        return copy;
    }
}
