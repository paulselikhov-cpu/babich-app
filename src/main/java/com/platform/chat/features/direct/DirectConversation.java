package com.platform.chat.features.direct;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "direct_conversations",
        uniqueConstraints = @UniqueConstraint(columnNames = {"first_id", "second_id"}),
        indexes = {@Index(columnList = "first_id,id"), @Index(columnList = "second_id,id")},
        check = @CheckConstraint(constraint = "first_id < second_id"))
class DirectConversation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "first_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ChatUser first;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "second_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ChatUser second;

    @Column(nullable = false)
    private long firstRead;

    @Column(nullable = false)
    private long secondRead;

    DirectConversation(ChatUser first, ChatUser second) {
        this.first = first;
        this.second = second;
    }

    ChatUser peer(long viewer) {
        return first.getId() == viewer ? second : first;
    }
}
